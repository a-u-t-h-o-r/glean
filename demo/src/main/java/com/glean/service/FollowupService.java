package com.glean.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.glean.ai.FollowupOrchestrator;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.common.web.SseRegistry;
import com.glean.config.GleanProperties;
import com.glean.domain.entity.Message;
import com.glean.domain.entity.Page;
import com.glean.domain.entity.Question;
import com.glean.domain.entity.Session;
import com.glean.mapper.MessageMapper;
import com.glean.mapper.PageMapper;
import com.glean.mapper.QuestionMapper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 追问（api-spec §5.4 / §6）：首字节前错误走 4xx JSON，流内错误发 error 事件，
 * 指代不明发 need_clarify（不报错，200）。
 */
@Service
public class FollowupService {

    private static final Logger log = LoggerFactory.getLogger(FollowupService.class);

    /** A133：追问正文上限（契约 v1.37 §5.3，超过即 9001）。 */
    private static final int MAX_CONTENT_CHARS = 4000;

    /** todos-038 P2：建页后的开场白固定文案（不调模型），N=0 时给换图提示。 */
    private static final String PAGE_ACK_MODEL = "PAGE_ACK";

    private static String pageAckText(long questionCount) {
        return questionCount > 0
                ? "这一页共 " + questionCount + " 题，答案显示在下方题目卡片。"
                : "这一页没识别出题目，可以点『重试』换一张图。";
    }

    private final SessionService sessionService;
    private final SolvePersistence persistence;
    private final FollowupOrchestrator orchestrator;
    private final SseRegistry registry;
    private final GleanProperties props;
    private final ObjectMapper objectMapper;
    private final ThreadPoolTaskExecutor sseExecutor;
    private final QuestionMapper questionMapper;
    private final MessageMapper messageMapper;
    private final PageMapper pageMapper;

    public FollowupService(SessionService sessionService, SolvePersistence persistence,
            FollowupOrchestrator orchestrator, SseRegistry registry, GleanProperties props,
            ObjectMapper objectMapper, @Qualifier("sseExecutor") ThreadPoolTaskExecutor sseExecutor,
            QuestionMapper questionMapper, MessageMapper messageMapper, PageMapper pageMapper) {
        this.sessionService = sessionService;
        this.persistence = persistence;
        this.orchestrator = orchestrator;
        this.registry = registry;
        this.props = props;
        this.objectMapper = objectMapper;
        this.sseExecutor = sseExecutor;
        this.questionMapper = questionMapper;
        this.messageMapper = messageMapper;
        this.pageMapper = pageMapper;
    }

    public SseEmitter followup(Long userId, Long sessionId, String content, JsonNode anchors, Long pageId) {
        // A133（契约 v1.37 §5.3）：pageId 非空时 content 可为空串（语义「直接解答这一页」）；
        // 两者都空才报 9001，且 details.fields.content 必填。
        boolean blankContent = content == null || content.isBlank();
        if (blankContent && pageId == null) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("content", "追问内容不能为空")));
        }
        if (content != null && content.length() > MAX_CONTENT_CHARS) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("content", "追问内容不能超过 " + MAX_CONTENT_CHARS + " 字（当前 "
                            + content.length() + " 字）")));
        }
        Long resolvedPageId = validatePage(userId, pageId);
        Session session = sessionService.loadOwned(userId, sessionId);
        if (session.getArchivedAt() != null) {
            throw new GleanException(ErrorCode.SESSION_ARCHIVED, Map.of("reason", "会话已归档，请新建会话"));
        }
        if (!registry.tryAcquireSolve(userId)) {
            throw new GleanException(ErrorCode.SOLVE_BUSY, Map.of("retryAfter", 5));
        }

        SseEmitter emitter = new SseEmitter(props.getSse().getTimeout().toMillis());
        try {
            registry.register(userId, emitter);
            emitter.onCompletion(() -> release(userId, emitter));
            emitter.onTimeout(() -> release(userId, emitter));
            emitter.onError(e -> release(userId, emitter));
            sseExecutor.execute(() -> run(userId, session, content, anchors, resolvedPageId, emitter));
        } catch (RuntimeException e) {
            release(userId, emitter);
            throw e;
        }
        return emitter;
    }

    private void run(Long userId, Session session, String content, JsonNode anchors, Long pageId,
            SseEmitter emitter) {
        Message message = null;
        try {
            // todos-038 P2：「空 content + pageId」= 建页后的开场白，不调模型，只落固定文本。
            boolean pageAck = (content == null || content.isBlank()) && pageId != null;
            String model = pageAck ? PAGE_ACK_MODEL : props.getAi().getDeepseek().getModel();
            String anchorsJson = anchors == null ? null : objectMapper.writeValueAsString(anchors);
            // A133：content_md 是 NOT NULL DEFAULT ''，空内容按空串落库（不写 null）
            message = persistence.beginFollowup(session, content == null ? "" : content, anchorsJson, model, pageId);
            String intent = session.getQuestionId() == null ? "CHAT" : "FOLLOWUP";
            send(emitter, "meta", mapOf(
                    "sessionId", session.getId(),
                    "messageId", message.getId(),
                    "questionId", session.getQuestionId(),
                    "intent", intent));
            if (pageAck) {
                sendPageAck(userId, session, pageId, message, emitter);
                return;
            }
            send(emitter, "status", mapOf("stage", "retrieving"));
            send(emitter, "status", mapOf("stage", "solving"));

            String questionMd = null;
            if (session.getQuestionId() != null) {
                Question question = questionMapper.selectById(session.getQuestionId());
                if (question != null) {
                    questionMd = question.getStemMd();
                }
            }
            String solutionMd = latestSolution(session.getId());
            // A131：无题面的会话走 chat 分支（chat.md + 永不 clarify）；有题面仍走 P3 追问
            boolean chatMode = session.getQuestionId() == null;

            FollowupOrchestrator.FollowupOutcome outcome = orchestrator.stream(questionMd, solutionMd,
                    content, anchors, userId, session.getId(), message.getId(), chatMode,
                    delta -> {
                        try {
                            send(emitter, "delta", mapOf("text", delta));
                        } catch (Exception ignored) {
                            // 客户端已断开：仍把内容落库
                        }
                    });

            message.setTokensIn(outcome.tokensIn());
            message.setTokensOut(outcome.tokensOut());

            if (outcome.failed()) {
                message.setContentMd(outcome.fullText() == null ? "" : outcome.fullText());
                persistence.finishFollowupFailure(message, outcome.errorMessage());
                send(emitter, "error", mapOf("code", outcome.errorCode(),
                        "message", outcome.errorMessage() == null ? "上游服务暂不可用" : outcome.errorMessage()));
                return;
            }

            if (outcome.clarify()) {
                message.setContentMd(outcome.clarifyQuestion() == null ? "" : outcome.clarifyQuestion());
                persistence.finishClarify(message, outcome.clarifyQuestion());
                send(emitter, "need_clarify", mapOf(
                        "question", outcome.clarifyQuestion(),
                        "options", outcome.clarifyOptions() == null ? List.of() : outcome.clarifyOptions()));
                send(emitter, "done", mapOf(
                        "messageId", message.getId(),
                        "usage", mapOf("tokensIn", outcome.tokensIn(), "tokensOut", outcome.tokensOut()),
                        "jobId", null));
                return;
            }

            message.setContentMd(outcome.fullText() == null ? "" : outcome.fullText());
            persistence.finishFollowupSuccess(message);
            send(emitter, "status", mapOf("stage", "selfcheck"));
            send(emitter, "done", mapOf(
                    "messageId", message.getId(),
                    "usage", mapOf("tokensIn", outcome.tokensIn(), "tokensOut", outcome.tokensOut()),
                    "jobId", null));
        } catch (RuntimeException e) {
            log.warn("followup failed sessionId={}", session.getId(), e);
            if (message != null) {
                try {
                    persistence.finishFollowupFailure(message, "追问失败，请重试");
                } catch (RuntimeException ignored) {
                    // 落库失败不再覆盖原始错误
                }
            }
            try {
                send(emitter, "error", mapOf("code", ErrorCode.INTERNAL_ERROR.code(),
                        "message", ErrorCode.INTERNAL_ERROR.message()));
            } catch (RuntimeException ignored) {
                // 流可能已断开
            }
        } finally {
            if (message != null) {
                try {
                    persistence.cleanupAfterDisconnect(session.getQuestionId(), message.getId());
                } catch (RuntimeException ignored) {
                    // 清理失败不影响已完成的响应
                }
            }
            // A126 自查：闸门必须在这里一起释放（否则该用户后续 SSE 永久 3003）
            release(userId, emitter);
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
                // 已完成
            }
        }
    }

    /**
     * A128：消息内题目卡（api-spec v1.33 §5.3）的 `pageId` 校验，全部在 SSE 首字节前完成。
     *
     * <p>页不存在或非本人 → `GLEAN-2006`；页状态不是 `parsed`（含 needs_review 与已软删）→
     * `GLEAN-2009`。不传则返回 null（不挂页，与老客户端兼容）。</p>
     */
    private Long validatePage(Long userId, Long pageId) {
        if (pageId == null) {
            return null;
        }
        Page page = pageMapper.selectById(pageId);
        if (page == null || page.getDeletedAt() != null || !userId.equals(page.getUserId())) {
            throw new GleanException(ErrorCode.NOT_FOUND, Map.of("pageId", pageId));
        }
        if (!"parsed".equals(page.getStatus())) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                    Map.of("reason", "页状态为 " + page.getStatus() + "，只有 parsed 页可挂到消息上"));
        }
        return pageId;
    }

    /**
     * todos-038 P2：建页后的开场白——不调用任何模型，题数从库统计，事件序列 meta → delta → done。
     * `model` 落 {@code PAGE_ACK}、`tokensIn/tokensOut` 恒 0，便于统计省下的模型调用次数。
     */
    private void sendPageAck(Long userId, Session session, Long pageId, Message message, SseEmitter emitter) {
        long questionCount = 0;
        if (pageId != null) {
            questionCount = questionMapper.selectCount(new LambdaQueryWrapper<Question>()
                    .eq(Question::getPageId, pageId)
                    .ne(Question::getSolveState, "invalid")
                    .isNull(Question::getDeletedAt));
        }
        String text = pageAckText(questionCount);
        message.setContentMd(text);
        message.setTokensIn(0);
        message.setTokensOut(0);
        persistence.finishFollowupSuccess(message);
        send(emitter, "delta", mapOf("text", text));
        send(emitter, "done", mapOf(
                "messageId", message.getId(),
                "usage", mapOf("tokensIn", 0, "tokensOut", 0),
                "jobId", null));
        log.info("page ack without model: sessionId={} pageId={} userId={} questionCount={}",
                session.getId(), pageId, userId, questionCount);
    }

    private String latestSolution(Long sessionId) {
        List<Message> messages = messageMapper.selectList(new LambdaQueryWrapper<Message>()
                .eq(Message::getSessionId, sessionId)
                .eq(Message::getRole, "ASSISTANT")
                .eq(Message::getStatus, "done")
                .orderByDesc(Message::getId)
                .last("LIMIT 1"));
        return messages.isEmpty() ? null : messages.get(0).getContentMd();
    }

    /**
     * 释放并发闸门（A126 自查发现）：`register/unregister` 只维护 emitter 集合，
     * 闸门在 `solving` 另一张表里，早期只调 `unregister` 会让该用户**永久** 429 GLEAN-3003
     * 直到进程重启。这里与 `SolveService` 对齐：unregister + releaseSolve 一起做。
     */
    private void release(Long userId, SseEmitter emitter) {
        registry.unregister(userId, emitter);
        registry.releaseSolve(userId);
    }

    private void send(SseEmitter emitter, String event, Map<String, Object> payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            emitter.send(SseEmitter.event().name(event).data(json, MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            throw new IllegalStateException("SSE 发送失败: " + event, e);
        }
    }

    private static Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }
}
