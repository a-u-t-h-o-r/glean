package com.glean.service;

import java.time.OffsetDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.glean.domain.entity.AsyncJob;
import com.glean.domain.entity.Message;
import com.glean.domain.entity.Page;
import com.glean.domain.entity.Question;
import com.glean.domain.entity.Session;
import com.glean.mapper.AsyncJobMapper;
import com.glean.mapper.MessageMapper;
import com.glean.mapper.PageMapper;
import com.glean.mapper.QuestionMapper;
import com.glean.mapper.SessionMapper;

/**
 * 求解过程中的落库（独立事务，由 sse- 线程调用，不能自调用 SolveService 的 @Transactional 方法）。
 * 状态机只在这里推进：question.solve_state 与 message.status。
 */
@Service
public class SolvePersistence {

    private final SessionMapper sessionMapper;
    private final MessageMapper messageMapper;
    private final QuestionMapper questionMapper;
    private final PageMapper pageMapper;
    private final AsyncJobMapper asyncJobMapper;

    public SolvePersistence(SessionMapper sessionMapper, MessageMapper messageMapper, QuestionMapper questionMapper,
            PageMapper pageMapper, AsyncJobMapper asyncJobMapper) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.questionMapper = questionMapper;
        this.pageMapper = pageMapper;
        this.asyncJobMapper = asyncJobMapper;
    }

    public record StartIds(Long sessionId, Long messageId) {
    }

    /** 建 SOLVE 会话 + 一条 streaming 的 ASSISTANT 消息（返回的 Message 已带 id 与 sessionId）。 */
    @Transactional
    public Message begin(Long userId, Question question, String model) {
        Session session = new Session();
        session.setUserId(userId);
        session.setQuestionId(question.getId());
        session.setMode("SOLVE");
        session.setTitle(titleOf(question.getStemMd()));
        session.setLastActiveAt(OffsetDateTime.now());
        sessionMapper.insert(session);

        Message message = new Message();
        message.setSessionId(session.getId());
        message.setRole("ASSISTANT");
        message.setContentMd("");
        message.setModel(model);
        message.setStatus("streaming");
        messageMapper.insert(message);

        question.setSolveState("running");
        question.setErrorMessage(null);
        questionMapper.updateById(question);
        return message;
    }

    /** 复用已有会话（retry 预建的 mode='SOLVE' 会话）开始求解，只追加 ASSISTANT 消息。 */
    @Transactional
    public Message beginInSession(Long sessionId, Question question, String model) {
        Message message = new Message();
        message.setSessionId(sessionId);
        message.setRole("ASSISTANT");
        message.setContentMd("");
        message.setModel(model);
        message.setStatus("streaming");
        messageMapper.insert(message);

        question.setSolveState("running");
        question.setErrorMessage(null);
        questionMapper.updateById(question);

        Session session = new Session();
        session.setId(sessionId);
        session.setLastActiveAt(OffsetDateTime.now());
        sessionMapper.updateById(session);
        return message;
    }
    @Transactional
    public void markRunning(Long questionId) {
        Question question = new Question();
        question.setId(questionId);
        question.setSolveState("running");
        questionMapper.updateById(question);
    }

    /** 流正常结束：message done + question done。 */
    @Transactional
    public void finishSuccess(Question question, Message message, String shortAnswer) {
        message.setStatus("done");
        messageMapper.updateById(message);

        question.setSolveState("done");
        question.setErrorMessage(null);
        // A119：只有本回流式解答成功产出的短答才写；抽不出（null）就保持 null，不回填历史题。
        if (shortAnswer != null && !shortAnswer.isBlank()) {
            question.setShortAnswer(shortAnswer);
        }
        questionMapper.updateById(question);

        Session session = new Session();
        session.setId(message.getSessionId());
        session.setLastActiveAt(OffsetDateTime.now());
        sessionMapper.updateById(session);
    }

    /** 流内失败：message failed + question failed（error_message 存人话）。 */
    @Transactional
    public void finishFailure(Question question, Message message, String errorMessage) {
        message.setStatus("failed");
        messageMapper.updateById(message);

        question.setSolveState("failed");
        question.setErrorMessage(truncate(errorMessage, 200));
        questionMapper.updateById(question);
    }

    /** 断流兜底：message 仍 streaming → failed；question 仍 running → failed。 */    @Transactional
    public void cleanupAfterDisconnect(Long questionId, Long messageId) {
        if (messageId != null) {
            Message message = messageMapper.selectById(messageId);
            if (message != null && "streaming".equals(message.getStatus())) {
                message.setStatus("failed");
                messageMapper.updateById(message);
            }
        }
        Question question = questionMapper.selectById(questionId);
        if (question != null && "running".equals(question.getSolveState())) {
            question.setSolveState("failed");
            question.setErrorMessage("求解中断，请重试");
            questionMapper.updateById(question);
        }
    }



    // ------------------------------------------------------------------ 追问（P3）

    /** 建 CHAT/SOLVE 会话（POST /api/sessions 用）；解题/追问会话由各自端点自动创建。 */
    @Transactional
    public Session createSession(Long userId, String mode, String title, Long questionId) {
        Session session = new Session();
        session.setUserId(userId);
        session.setQuestionId(questionId);
        session.setMode(mode);
        session.setTitle(title);
        session.setLastActiveAt(OffsetDateTime.now());
        sessionMapper.insert(session);
        return session;
    }

    /**
     * 追问开始：落一条 USER 消息（done）+ 一条 streaming 的 ASSISTANT 消息，
     * parent_message_id 指向被回复的 USER 消息（api-spec §5.6 消息模型）。
     */
    @Transactional
    public Message beginFollowup(Session session, String userContentMd, String anchorsJson, String model,
            Long pageId) {
        Message user = new Message();
        user.setSessionId(session.getId());
        user.setPageId(pageId);
        user.setRole("USER");
        user.setContentMd(userContentMd == null ? "" : userContentMd);
        user.setAnchors(anchorsJson);
        user.setStatus("done");
        messageMapper.insert(user);

        Message answer = new Message();
        answer.setSessionId(session.getId());
        answer.setParentMessageId(user.getId());
        answer.setPageId(pageId);
        answer.setRole("ASSISTANT");
        answer.setContentMd("");
        answer.setModel(model);
        answer.setStatus("streaming");
        messageMapper.insert(answer);

        Session touch = new Session();
        touch.setId(session.getId());
        touch.setLastActiveAt(OffsetDateTime.now());
        sessionMapper.updateById(touch);
        return answer;
    }

    @Transactional
    public void finishFollowupSuccess(Message message) {
        message.setStatus("done");
        messageMapper.updateById(message);
        Session session = new Session();
        session.setId(message.getSessionId());
        session.setLastActiveAt(OffsetDateTime.now());
        sessionMapper.updateById(session);
    }

    @Transactional
    public void finishFollowupFailure(Message message, String errorMessage) {
        message.setStatus("failed");
        messageMapper.updateById(message);
    }

    /** 指代不明：message.status='clarify'，正文存澄清问句（api-spec §4.1 messageStatus）。 */
    @Transactional
    public void finishClarify(Message message, String question) {
        message.setStatus("clarify");
        message.setContentMd(question == null ? "" : question);
        messageMapper.updateById(message);
    }
    /**
     * A62（api-spec v1.16 §4.3）：可解性复核判定题面确实不足 → 本题作废。
     * 状态机只走 running→invalid（不经过 done），message 照常 done（解答本身流完了）。
     */
    @Transactional
    public void finishInvalid(Question question, Message message) {
        message.setStatus("done");
        messageMapper.updateById(message);

        questionMapper.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<Question>lambdaUpdate()
                .eq(Question::getId, question.getId())
                .set(Question::getSolveState, "invalid")
                .set(Question::getErrorMessage, truncate("题面疑似不完整（未入库）：可重新框选/重拍，或放弃这题", 200)));
        question.setSolveState("invalid");

        Session session = new Session();
        session.setId(message.getSessionId());
        session.setLastActiveAt(OffsetDateTime.now());
        sessionMapper.updateById(session);
    }

    /**
     * A56：把质量块（含 solvability）写进 message.quality，逐键合并，不覆盖已有键。
     * 注意：quality/refs 是 jsonb 列，UpdateWrapper 的普通 set() 会绑成 varchar 导致
     * `column "quality" is of type jsonb but expression is of type character varying`，
     * 必须用 setSql 显式 ::jsonb 转型。
     */
    @Transactional
    public void saveQuality(Long messageId, String qualityJson) {
        messageMapper.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<Message>lambdaUpdate()
                .eq(Message::getId, messageId)
                .setSql("quality = {0}::jsonb", qualityJson));
    }

    /** A60：把来源清单写进 message.refs（trace 端点从这里读 sources），同样需要 ::jsonb 转型。 */
    @Transactional
    public void saveRefs(Long messageId, String refsJson) {
        messageMapper.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<Message>lambdaUpdate()
                .eq(Message::getId, messageId)
                .setSql("refs = {0}::jsonb", refsJson));
    }

    /** 供页面状态回读（M1 不改 page.status）。 */
    @Transactional(readOnly = true)
    public Page pageOf(Long pageId) {
        return pageMapper.selectById(pageId);
    }

    private String titleOf(String stemMd) {
        String title = stemMd == null ? "" : stemMd.replaceAll("\\s+", " ").trim();
        return truncate(title, 60);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
