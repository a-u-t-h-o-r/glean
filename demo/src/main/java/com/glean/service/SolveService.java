package com.glean.service;

import java.util.ArrayList;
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

import com.glean.ai.SolvabilityChecker;
import com.glean.ai.SolveOrchestrator;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.common.util.ShortAnswerExtractor;
import com.glean.common.web.SseRegistry;
import com.glean.config.GleanProperties;
import com.glean.domain.dto.SolveRequest;
import com.glean.domain.entity.Message;
import com.glean.domain.entity.Question;
import com.glean.domain.entity.Session;
import com.glean.mapper.MethodCandidateRow;

import tools.jackson.databind.ObjectMapper;

/**
 * 单题求解（api-spec §5.3 / §6）：首字节前错误走 4xx JSON，流内错误发 error 事件。
 * 事件载荷键只允许：meta{sessionId,messageId,questionId,intent}、status{stage}、delta{text}、
 * done{messageId,usage{tokensIn,tokensOut},jobId}、error{code,message}。
 */
@Service
public class SolveService {

    private static final Logger log = LoggerFactory.getLogger(SolveService.class);

    /** A59/A60：单次最多注入 2 条参考方法（1–2 条，过多会挤占正文预算）。 */
    private static final int METHOD_INJECTION_LIMIT = 2;

    private final PageService pageService;
    private final SolvePersistence persistence;
    private final SolveOrchestrator orchestrator;
    private final SseRegistry registry;
    private final GleanProperties props;
    private final ObjectMapper objectMapper;
    private final ThreadPoolTaskExecutor sseExecutor;
    private final SedimentPipeline sedimentPipeline;
    private final SessionService sessionService;
    private final SolvabilityChecker solvabilityChecker;
    private final MethodRetrievalService methodRetrievalService;

    public SolveService(PageService pageService, SolvePersistence persistence, SolveOrchestrator orchestrator,
            SseRegistry registry, GleanProperties props, ObjectMapper objectMapper,
            @Qualifier("sseExecutor") ThreadPoolTaskExecutor sseExecutor, SedimentPipeline sedimentPipeline,
            SessionService sessionService, SolvabilityChecker solvabilityChecker,
            MethodRetrievalService methodRetrievalService) {
        this.pageService = pageService;
        this.persistence = persistence;
        this.orchestrator = orchestrator;
        this.registry = registry;
        this.props = props;
        this.objectMapper = objectMapper;
        this.sseExecutor = sseExecutor;
        this.sedimentPipeline = sedimentPipeline;
        this.sessionService = sessionService;
        this.solvabilityChecker = solvabilityChecker;
        this.methodRetrievalService = methodRetrievalService;
    }

    public SseEmitter solve(Long userId, Long questionId, SolveRequest request) {
        if (request != null && request.style() != null && !"step_by_step".equals(request.style())) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("style", "style 目前只支持 step_by_step")));
        }
        if (request != null && request.subject() != null && !"MATH".equals(request.subject())
                && !"NETWORK".equals(request.subject())) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("subject", "subject 只能是 MATH 或 NETWORK")));
        }
        Question question = pageService.loadOwnedQuestion(userId, questionId);
        if ("done".equals(question.getSolveState())) {
            throw new GleanException(ErrorCode.SESSION_ARCHIVED, Map.of("reason", "题目已解答，如需重新求解请先 retry"));
        }
        // api-spec v1.16 §5.3：invalid（题面经复核确认不足）不可直接求解，需先 crop 替换题面。
        if ("invalid".equals(question.getSolveState())) {
            throw new GleanException(ErrorCode.SESSION_ARCHIVED,
                    Map.of("reason", "题面疑似不完整，先用 POST /api/questions/" + questionId + "/crop 替换题面再解"));
        }
        Long reuseSessionId = null;
        if (request != null && request.sessionId() != null) {
            Session existing = sessionService.loadOwned(userId, request.sessionId());
            if (existing.getArchivedAt() != null) {
                throw new GleanException(ErrorCode.SESSION_ARCHIVED, Map.of("reason", "会话已归档，请新建会话"));
            }
            reuseSessionId = existing.getId();
        }        if (!registry.tryAcquireSolve(userId)) {
            throw new GleanException(ErrorCode.SOLVE_BUSY, Map.of("retryAfter", 5));
        }

        SseEmitter emitter = new SseEmitter(props.getSse().getTimeout().toMillis());
        try {
            persistence.markRunning(questionId);
            registry.register(userId, emitter);
            emitter.onCompletion(() -> release(userId, emitter));
            emitter.onTimeout(() -> release(userId, emitter));
            emitter.onError(e -> release(userId, emitter));
            String subject = request == null || request.subject() == null ? question.getSubject() : request.subject();
            String hint = request == null ? null : request.hint();
            final Long sessionForRun = reuseSessionId;
            sseExecutor.execute(() -> run(userId, question, subject, hint, sessionForRun, emitter));
        } catch (RuntimeException e) {
            release(userId, emitter);
            throw e;
        }
        return emitter;
    }

    private void run(Long userId, Question question, String subject, String hint, Long reuseSessionId,
            SseEmitter emitter) {
        Message message = null;
        boolean succeeded = false;
        String errorCode = null;
        String errorMessage = null;
        Long jobId = null;
        try {
            message = reuseSessionId == null
                    ? persistence.begin(userId, question, props.getAi().getDeepseek().getModel())
                    : persistence.beginInSession(reuseSessionId, question, props.getAi().getDeepseek().getModel());
            send(emitter, "meta", mapOf(
                    "sessionId", message.getSessionId(),
                    "messageId", message.getId(),
                    "questionId", question.getId(),
                    "intent", "NEW_SOLVE"));
            send(emitter, "status", mapOf("stage", "retrieving"));
            send(emitter, "status", mapOf("stage", "solving"));

            StringBuilder content = new StringBuilder();
            // A60/A61：开关关闭时取数返回空列表，提示词与未接线时逐字一致。
            List<MethodCandidateRow> methods = props.getAi().getMethodInjection().isEnabled()
                    ? methodRetrievalService.retrieve(subject, METHOD_INJECTION_LIMIT).candidates()
                    : List.of();
            if (!methods.isEmpty()) {
                persistence.saveRefs(message.getId(), refsJson(methods));
            }
            SolveOrchestrator.StreamOutcome outcome = orchestrator.stream(question.getStemMd(), subject, hint, methods,
                    userId, message.getSessionId(), message.getId(), delta -> {
                        content.append(delta);
                        try {
                            send(emitter, "delta", mapOf("text", delta));
                        } catch (Exception ignored) {
                            // 客户端已断开：仍把内容落库
                        }
                    });

            send(emitter, "status", mapOf("stage", "selfcheck"));

            message.setContentMd(content.toString());
            message.setTokensIn(outcome.tokensIn());
            message.setTokensOut(outcome.tokensOut());
            if (outcome.failed()) {
                errorCode = outcome.errorCode();
                errorMessage = outcome.errorMessage();
                persistence.finishFailure(question, message, errorMessage);
                send(emitter, "error", mapOf("code", errorCode, "message", errorMessage));
            } else {
                // A62（api-spec v1.16）：先做可解性复核——逃生舱措辞一旦命中就复核；
                // 若复核确认「题面确实不足」，本题作废（solveState=invalid），
                // 跳过 P4 沉淀抽取、不建 async_job（done.jobId=null）。
                SolvabilityChecker.SolvabilityResult review = reviewIfSuspected(userId, question, subject,
                        message, content.toString());
                if (review != null && !review.solvable()) {
                    persistence.finishInvalid(question, message);
                    jobId = null;
                    succeeded = true;
                    send(emitter, "done", mapOf(
                            "messageId", message.getId(),
                            "usage", mapOf("tokensIn", message.getTokensIn(), "tokensOut", message.getTokensOut()),
                            "jobId", null));
                } else {
                    // A119（api-spec v1.29）：成功定稿时才从「## 最终答案」抽首句，抽不出就是 null。
                    // todos-038 P3（v1.40）：带上题面，按题型取（选择题 → 字母，填空/计算 → 结果）。
                    persistence.finishSuccess(question, message,
                            ShortAnswerExtractor.extract(question.getStemMd(), content.toString()));
                    // M2：入队真任务（SEDIMENT_EXTRACT），done 事件先带 jobId，再异步执行；
                    // 任务失败不影响本次解答（backend-guide §12）。
                    jobId = sedimentPipeline.enqueue(userId, question.getId(), message.getSessionId(),
                            message.getId());
                    succeeded = true;
                    send(emitter, "done", mapOf(
                            "messageId", message.getId(),
                            "usage", mapOf("tokensIn", message.getTokensIn(), "tokensOut", message.getTokensOut()),
                            "jobId", jobId));
                    sedimentPipeline.dispatch(jobId);
                }
            }
        } catch (Exception e) {
            log.warn("求解流异常 userId={} questionId={} err={}", userId, question.getId(), e.toString());
            errorCode = ErrorCode.INTERNAL_ERROR.code();
            errorMessage = "求解失败，请稍后重试";
            if (message != null) {
                try {
                    persistence.finishFailure(question, message, errorMessage);
                } catch (Exception ignored) {
                    // 落库失败也要保证流关闭
                }
            }
            try {
                send(emitter, "error", mapOf("code", errorCode, "message", errorMessage));
            } catch (Exception ignored) {
                // 客户端已断开
            }
        } finally {
            Long messageId = message == null ? null : message.getId();
            try {
                persistence.cleanupAfterDisconnect(question.getId(), messageId);
            } catch (Exception e) {
                log.debug("断流清理失败 questionId={} err={}", question.getId(), e.toString());
            }
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // 已关闭
            }
            release(userId, emitter);
            if (!succeeded) {
                log.info("求解未成功结束 questionId={} code={} message={}", question.getId(), errorCode, errorMessage);
            }
        }
    }

    /**
     * A56/A62：正文命中逃生舱措辞时才触发可解性复核（低成本触发，避免每题多花一次调用）。
     * 复核结果并入 message.quality.solvability，供 trace 与后续闸门复用。
     */
    private SolvabilityChecker.SolvabilityResult reviewIfSuspected(Long userId, Question question, String subject,
            Message message, String solutionMd) {
        if (solvabilityChecker.detectAndLog(solutionMd, question.getId()) == null) {
            return null;
        }
        SolvabilityChecker.SolvabilityResult review = solvabilityChecker.check(question.getStemMd(), subject,
                "escape-hatch", userId, message.getSessionId(), message.getId());
        if (review == null) {
            return null;
        }
        try {
            Map<String, Object> quality = new LinkedHashMap<>();
            if (message.getQuality() != null && !message.getQuality().isBlank()) {
                tools.jackson.databind.JsonNode existing = objectMapper.readTree(message.getQuality());
                if (existing != null && existing.isObject()) {
                    existing.properties().forEach(entry -> quality.put(entry.getKey(), entry.getValue()));
                }
            }
            Map<String, Object> block = new LinkedHashMap<>();
            block.put("trigger", "escape-hatch");
            block.put("solvable", review.solvable());
            block.put("reason", review.reason());
            block.put("triedApproaches", review.triedApproaches());
            block.put("answer", review.answer());
            quality.put("solvability", block);
            String json = objectMapper.writeValueAsString(quality);
            message.setQuality(json);
            persistence.saveQuality(message.getId(), json);
        } catch (Exception e) {
            log.debug("写 message.quality 失败 id={} err={}", message.getId(), e.toString());
        }
        return review;
    }

    /** A60：sources 形如 [{type:"method",id,title(知识点 code),used:false}]，写入 message.refs。 */
    private String refsJson(List<MethodCandidateRow> methods) {
        List<Map<String, Object>> sources = new ArrayList<>();
        for (MethodCandidateRow method : methods) {
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("type", "method");
            source.put("id", method.id());
            source.put("title", method.code());
            source.put("used", Boolean.FALSE);
            sources.add(source);
        }
        try {
            return objectMapper.writeValueAsString(sources);
        } catch (Exception e) {
            log.warn("写 message.refs 失败 size={} err={}", sources.size(), e.toString());
            return null;
        }
    }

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

    private Map<String, Object> mapOf(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }
}
