package com.glean.service;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.glean.ai.SedimentExtractor;
import com.glean.ai.SedimentExtractor.SedimentDraft;
import com.glean.ai.SedimentExtractor.SedimentResult;
import com.glean.ai.SolvabilityChecker;
import com.glean.domain.entity.AsyncJob;
import com.glean.domain.entity.KnowledgePoint;
import com.glean.domain.entity.Message;
import com.glean.domain.entity.PublicQuestion;
import com.glean.domain.entity.Question;
import com.glean.domain.entity.Sediment;
import com.glean.domain.entity.Session;
import com.glean.mapper.AsyncJobMapper;
import com.glean.mapper.KnowledgePointMapper;
import com.glean.mapper.MessageMapper;
import com.glean.mapper.PublicQuestionMapper;
import com.glean.mapper.QuestionMapper;
import com.glean.mapper.SedimentMapper;
import com.glean.mapper.SessionMapper;

import jakarta.annotation.PostConstruct;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 沉淀链路（M2 第一块）：求解结束后入队 async_job(type=SEDIMENT_EXTRACT) → 本类执行
 * P4 抽取（{@link SedimentExtractor}）→ 质量闸门（{@link GateService}）→ 落 sediment → 生成 embedding。
 * 任务失败不得回滚 message/question 的 done（backend-guide §12）。
 */
@Service
public class SedimentPipeline {

    private static final Logger log = LoggerFactory.getLogger(SedimentPipeline.class);

    private final AsyncJobMapper asyncJobMapper;
    private final QuestionMapper questionMapper;
    private final SessionMapper sessionMapper;
    private final MessageMapper messageMapper;
    private final SedimentMapper sedimentMapper;
    private final KnowledgePointMapper knowledgePointMapper;

    private final PublicQuestionMapper publicQuestionMapper;
    private final SedimentExtractor extractor;
    private final GateService gateService;
    private final SolvabilityChecker solvabilityChecker;
    private final EmbeddingService embeddingService;
    private final JsonMapper jsonMapper;
    private final Executor jobExecutor;

    public SedimentPipeline(AsyncJobMapper asyncJobMapper, QuestionMapper questionMapper, SessionMapper sessionMapper,
            MessageMapper messageMapper, SedimentMapper sedimentMapper, KnowledgePointMapper knowledgePointMapper,
            PublicQuestionMapper publicQuestionMapper,
            SedimentExtractor extractor, GateService gateService, SolvabilityChecker solvabilityChecker,
            EmbeddingService embeddingService,
            JsonMapper jsonMapper, @Qualifier("jobExecutor") Executor jobExecutor) {
        this.asyncJobMapper = asyncJobMapper;
        this.questionMapper = questionMapper;
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.sedimentMapper = sedimentMapper;
        this.knowledgePointMapper = knowledgePointMapper;
        this.publicQuestionMapper = publicQuestionMapper;
        this.extractor = extractor;
        this.gateService = gateService;
        this.solvabilityChecker = solvabilityChecker;
        this.embeddingService = embeddingService;
        this.jsonMapper = jsonMapper;
        this.jobExecutor = jobExecutor;
    }

    /** 兜底：队列满或进程重启后，把停留 queued 的任务重新提交（backend-guide §12）。 */
    @PostConstruct
    void requeueOnStartup() {
        try {
            List<AsyncJob> queued = asyncJobMapper.selectList(Wrappers.<AsyncJob>lambdaQuery()
                    .eq(AsyncJob::getStatus, "queued")
                    .orderByAsc(AsyncJob::getId)
                    .last("limit 20"));
            for (AsyncJob job : queued) {
                dispatch(job.getId());
            }
        } catch (RuntimeException e) {
            log.warn("启动重排 queued 任务失败: {}", e.toString());
        }
    }

    /** 入队一条真任务并返回 jobId（供 solve 的 done 事件携带）。 */
    public Long enqueue(Long userId, Long questionId, Long sessionId, Long messageId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("questionId", questionId);
        if (sessionId != null) {
            payload.put("sessionId", sessionId);
        }
        if (messageId != null) {
            payload.put("messageId", messageId);
        }
        AsyncJob job = new AsyncJob();
        job.setUserId(userId);
        job.setType("SEDIMENT_EXTRACT");
        job.setStatus("queued");
        job.setPayload(writeJson(payload));
        job.setAttempts(0);
        asyncJobMapper.insert(job);
        return job.getId();
    }

    /** 提交到 job- 线程池；队列满时留 queued，由兜底扫描重提。 */
    public void dispatch(Long jobId) {
        try {
            jobExecutor.execute(() -> run(jobId));
        } catch (RuntimeException e) {
            log.warn("提交沉淀任务失败，保持 queued jobId={} err={}", jobId, e.toString());
        }
    }

    /** 执行一条沉淀任务（幂等：同 question 已有未删沉淀则更新）。 */
    public void run(Long jobId) {
        AsyncJob job = asyncJobMapper.selectById(jobId);
        if (job == null || !"queued".equals(job.getStatus())) {
            return;
        }
        job.setStatus("running");
        job.setAttempts((job.getAttempts() == null ? 0 : job.getAttempts()) + 1);
        job.setStartedAt(OffsetDateTime.now());
        asyncJobMapper.updateById(job);

        if ("EMBED_BACKFILL".equals(job.getType())) {
            runBackfill(job);
            return;
        }

        Long questionId = readLong(job.getPayload(), "questionId");
        Question question = questionId == null ? null : questionMapper.selectById(questionId);
        if (question == null || question.getDeletedAt() != null) {
            finish(job, "failed", null, "题目不存在或已删除");
            return;
        }
        Message answer = latestAssistantMessage(questionId);
        String solutionMd = answer == null ? "" : answer.getContentMd();
        String followupChain = followupChain(questionId);

        SedimentResult result = extractor.extract(question.getStemMd(), solutionMd, followupChain, job.getUserId(),
                answer == null ? null : answer.getSessionId(), answer == null ? null : answer.getId());
        if (result.failed() || result.draft() == null) {
            retryOrFail(job, "沉淀没整理成功，可重试");
            return;
        }

        SedimentDraft draft = result.draft();
        SolvabilityChecker.SolvabilityResult solvability = existingSolvability(answer);
        boolean escapeHatch = solvabilityChecker.detectAndLog(solutionMd, question.getId()) != null;
        if (solvability == null && solvabilityChecker.shouldReview(solutionMd, draft.confidence())) {
            String trigger = escapeHatch ? "escape-hatch" : "low-confidence";
            solvability = solvabilityChecker.check(question.getStemMd(), question.getSubject(), trigger,
                    job.getUserId(), answer == null ? null : answer.getSessionId(),
                    answer == null ? null : answer.getId());
            storeQuality(answer, trigger, solvability);
        }
        // A62（api-spec v1.16）：复核确认题面确实不足 → 本题作废，不落 sediment。
        if (solvability != null && !solvability.solvable()) {
            markInvalid(question);
            Map<String, Object> invalidPayload = new LinkedHashMap<>();
            invalidPayload.put("sedimentId", null);
            invalidPayload.put("status", "invalid");
            invalidPayload.put("gatePassed", false);
            finish(job, "done", writeJson(invalidPayload), null);
            return;
        }
        GateService.GateResult gate = gateService.evaluate(draft, followupChain, solvability,
                question.getStemMd());
        String status = gate.passed() ? "pending" : "draft";
        // A135（v1.38 §3.1）：答案自身不可信时，short_answer 必须置 null —— 它会被卡片正面/复习直接展示，
        // 留成 `极限值为 \$` 这类畸形值比留空更糟。规则 fail 一律清空（不只 wellFormed：正文与 final_answer
        // 打架时，short_answer 取的是正文那句，同样不可信）。
        if (answerGateFailed(gate)) {
            questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                    .eq(Question::getId, question.getId())
                    .setSql("short_answer = null"));
            question.setShortAnswer(null);
            log.info("short_answer cleared: questionId={} reason=answer gate failed", question.getId());
        }
        String gateReport = writeJson(gate.report().stream().map(rule -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("rule", rule.rule());
            item.put("result", rule.result());
            item.put("reason", rule.reason());
            return item;
        }).toList());
        String knowledgePointIds = matchKnowledgePoints(draft.knowledgePointNames(), question.getSubject(),
                question.getId());

        Sediment sediment = upsertSediment(job.getUserId(), question, answer, draft, status, gateReport,
                knowledgePointIds);
        float[] vector = embeddingService.embed(embeddingText(draft), job.getUserId());
        if (vector != null) {
            sediment.setEmbedding(vector);
            sedimentMapper.updateById(sediment);
        }

        Map<String, Object> resultPayload = new LinkedHashMap<>();
        resultPayload.put("sedimentId", sediment.getId());
        resultPayload.put("status", status);
        resultPayload.put("gatePassed", gate.passed());
        finish(job, "done", writeJson(resultPayload), null);
    }

    /** A21：按 job.payload.sedimentIds 回填 embedding，单批由排队方限制在 20 条内。 */
    private void runBackfill(AsyncJob job) {
        List<Long> ids = new ArrayList<>();
        JsonNode payload = job.getPayload() == null ? null : jsonMapper.readTree(job.getPayload());
        if (payload != null && payload.get("sedimentIds") != null && payload.get("sedimentIds").isArray()) {
            for (JsonNode n : payload.get("sedimentIds")) {
                if (n.isNumber()) {
                    ids.add(n.asLong());
                }
            }
        }
        List<Long> publicIds = new ArrayList<>();
        if (payload != null && payload.get("publicQuestionIds") != null && payload.get("publicQuestionIds").isArray()) {
            for (JsonNode n : payload.get("publicQuestionIds")) {
                if (n.isNumber()) {
                    publicIds.add(n.asLong());
                }
            }
        }
        int updated = 0;
        int publicUpdated = 0;
        for (Long id : ids) {
            Sediment sediment = sedimentMapper.selectById(id);
            if (sediment == null || sediment.getDeletedAt() != null || sediment.getEmbedding() != null) {
                continue;
            }
            float[] vector = embeddingService.embed(embeddingTextOf(sediment), job.getUserId());
            if (vector == null) {
                continue;
            }
            sediment.setEmbedding(vector);
            sedimentMapper.updateById(sediment);
            updated++;
        }
        for (Long id : publicIds) {
            PublicQuestion publicQuestion = publicQuestionMapper.selectById(id);
            if (publicQuestion == null || publicQuestion.getEmbedding() != null) {
                continue;
            }
            float[] vector = embeddingService.embed(embeddingTextOf(publicQuestion), job.getUserId());
            if (vector == null) {
                continue;
            }
            publicQuestion.setEmbedding(vector);
            publicQuestionMapper.updateById(publicQuestion);
            updated++;
            publicUpdated++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("updated", updated);
        result.put("publicUpdated", publicUpdated);
        finish(job, "done", writeJson(result), null);
    }

    private String embeddingTextOf(PublicQuestion publicQuestion) {
        return (publicQuestion.getStemMd() == null ? "" : publicQuestion.getStemMd()) + "\n\n"
                + (publicQuestion.getSolutionMd() == null ? "" : publicQuestion.getSolutionMd());
    }

    private String embeddingTextOf(Sediment sediment) {
        return (sediment.getStemMd() == null ? "" : sediment.getStemMd()) + "\n\n"
                + (sediment.getSolutionMd() == null ? "" : sediment.getSolutionMd());
    }
    private void retryOrFail(AsyncJob job, String message) {
        int attempts = job.getAttempts() == null ? 1 : job.getAttempts();
        if (attempts <= 2) {
            job.setStatus("queued");
            job.setErrorMessage(message);
            asyncJobMapper.updateById(job);
            dispatch(job.getId());
            return;
        }
        finish(job, "failed", null, message);
    }

    private void finish(AsyncJob job, String status, String result, String errorMessage) {
        job.setStatus(status);
        if (result != null) {
            job.setResult(result);
        }
        job.setErrorMessage(errorMessage == null ? null : truncate(errorMessage, 300));
        job.setFinishedAt(OffsetDateTime.now());
        asyncJobMapper.updateById(job);
    }

    private Sediment upsertSediment(Long userId, Question question, Message answer, SedimentDraft draft, String status,
            String gateReport, String knowledgePointIds) {
        Sediment existing = sedimentMapper.selectOne(Wrappers.<Sediment>lambdaQuery()
                .eq(Sediment::getUserId, userId)
                .eq(Sediment::getQuestionId, question.getId())
                .isNull(Sediment::getDeletedAt)
                .last("limit 1"));
        Sediment sediment = existing == null ? new Sediment() : existing;
        sediment.setUserId(userId);
        sediment.setQuestionId(question.getId());
        sediment.setSessionId(answer == null ? null : answer.getSessionId());
        sediment.setMessageId(answer == null ? null : answer.getId());
        sediment.setSubject(question.getSubject() == null ? "MATH" : question.getSubject());
        sediment.setStemMd(draft.stemMd());
        sediment.setSolutionMd(draft.solutionMd());
        sediment.setFinalAnswer(draft.finalAnswer());
        sediment.setMethodMd(draft.methodMd());
        sediment.setPitfallsMd(draft.pitfallsMd());
        sediment.setErrorCauseMd(draft.errorCauseMd());
        sediment.setErrorCauseSource("SYSTEM_GUESS");
        sediment.setKnowledgePointIds(knowledgePointIds);
        sediment.setKnowledgePointNames(writeJson(draft.knowledgePointNames()));
        sediment.setGateReport(gateReport);
        sediment.setStatus(status);
        sediment.setConfidence(draft.confidence());
        if (existing == null) {
            sediment.setVersion(0);
            sedimentMapper.insert(sediment);
        } else {
            sedimentMapper.updateById(sediment);
        }
        return sediment;
    }

    /**
     * 知识点名 → id（A20 + A34）：先按 {@code name} 等值匹配，再按 {@code aliases} 数组元素等值匹配
     * （均忽略大小写、限定同 subject 且在架 is_active）。不做包含/模糊匹配，避免「极限」挂到全部极限点。
     *
     * <p>命中率低于 0.5 时打 WARN（A34 要求的可观测）：否则「库里全是陌生」只能靠用户抱怨才发现。
     * 骨架表为空或全部未命中时返回 null（§9.5 知识点挂载失败降级，不因此失败任务）。
     */
    private String matchKnowledgePoints(List<String> names, String subject, Long questionId) {
        if (names == null || names.isEmpty()) {
            return null;
        }
        List<Long> ids = new ArrayList<>();
        List<String> asked = new ArrayList<>();
        List<Long> matchedTerms = new ArrayList<>();
        for (String raw : names) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String term = normalizeTerm(raw);
            if (term.isEmpty() || asked.contains(term)) {
                continue;
            }
            asked.add(term);
            Long id = knowledgePointMapper.selectIdByTerm(subject, term);
            if (id != null) {
                matchedTerms.add(id);
                if (!ids.contains(id)) {
                    ids.add(id);
                }
            }
        }
        if (!asked.isEmpty() && (double) matchedTerms.size() / asked.size() < 0.5) {
            log.warn("kp match rate low: questionId={}, asked={}, matched={}", questionId, asked,
                    ids);
        }
        return ids.isEmpty() ? null : writeJson(ids);
    }

    /** 词面归一化：去首尾空白、压缩内部连续空白（大小写与话术由 SQL 的 lower() 处理）。 */
    private static String normalizeTerm(String raw) {
        return raw.trim().replaceAll("\\s+", " ");
    }

    private String embeddingText(SedimentDraft draft) {
        return (draft.stemMd() == null ? "" : draft.stemMd()) + "\n\n" + (draft.solutionMd() == null ? "" : draft.solutionMd());
    }

    private Message latestAssistantMessage(Long questionId) {
        Session session = sessionMapper.selectOne(Wrappers.<Session>lambdaQuery()
                .eq(Session::getQuestionId, questionId)
                .orderByDesc(Session::getId)
                .last("limit 1"));
        if (session == null) {
            return null;
        }
        return messageMapper.selectOne(Wrappers.<Message>lambdaQuery()
                .eq(Message::getSessionId, session.getId())
                .eq(Message::getRole, "ASSISTANT")
                .eq(Message::getStatus, "done")
                .orderByDesc(Message::getId)
                .last("limit 1"));
    }

    /** 追问链：同一题目下 USER 消息（M1 只有求解会话，故通常为空 → 闸门错因规则按「无依据」处理）。 */
    private String followupChain(Long questionId) {
        List<Session> sessions = sessionMapper.selectList(Wrappers.<Session>lambdaQuery()
                .eq(Session::getQuestionId, questionId));
        if (sessions.isEmpty()) {
            return null;
        }
        List<Long> sessionIds = sessions.stream().map(Session::getId).toList();
        List<Message> asks = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                .in(Message::getSessionId, sessionIds)
                .eq(Message::getRole, "USER")
                .orderByAsc(Message::getId)
                .last("limit 20"));
        if (asks.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (Message ask : asks) {
            sb.append("- ").append(ask.getContentMd() == null ? "" : ask.getContentMd()).append('\n');
        }
        return sb.toString();
    }

    /** A56：把复核结果并进 message.quality（前端 §9 证据①要求可查）。 */
    private void storeQuality(Message answer, String trigger, SolvabilityChecker.SolvabilityResult solvability) {
        if (answer == null) {
            return;
        }
        Map<String, Object> quality = new LinkedHashMap<>();
        if (answer.getQuality() != null && !answer.getQuality().isBlank()) {
            try {
                JsonNode existing = jsonMapper.readTree(answer.getQuality());
                if (existing != null && existing.isObject()) {
                    existing.properties().forEach(entry -> quality.put(entry.getKey(), entry.getValue()));
                }
            } catch (RuntimeException e) {
                log.debug("message.quality 解析失败 id={} err={}", answer.getId(), e.toString());
            }
        }
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("trigger", trigger);
        if (solvability == null) {
            block.put("solvable", null);
            block.put("reason", "复核调用失败，未参与闸门判定");
            block.put("triedApproaches", List.of());
        } else {
            block.put("solvable", solvability.solvable());
            block.put("reason", solvability.reason());
            block.put("triedApproaches", solvability.triedApproaches());
        }
        quality.put("solvability", block);
        String json = writeJson(quality);
        if (json == null) {
            return;
        }
        Message update = new Message();
        update.setId(answer.getId());
        update.setQuality(json);
        try {
            messageMapper.updateById(update);
        } catch (RuntimeException e) {
            log.warn("写 message.quality 失败 id={} err={}", answer.getId(), e.toString());
        }
    }

    /** A62：题面作废——question.solve_state 置 invalid（api-spec v1.16 §4.3 running→invalid）。 */
    private void markInvalid(Question question) {
        try {
            questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                    .eq(Question::getId, question.getId())
                    .set(Question::getSolveState, "invalid")
                    .set(Question::getErrorMessage, "题面疑似不完整（未入库）：可重新框选/重拍，或放弃这题"));
            log.info("题面作废 questionId={} reason=solvability", question.getId());
        } catch (RuntimeException e) {
            log.warn("置 invalid 失败 questionId={} err={}", question.getId(), e.toString());
        }
    }

    /** 复用求解阶段已写入的复核结果（同一份解答不重复调用模型）。 */
    private SolvabilityChecker.SolvabilityResult existingSolvability(Message answer) {
        if (answer == null || answer.getQuality() == null || answer.getQuality().isBlank()) {
            return null;
        }
        try {
            JsonNode solvability = jsonMapper.readTree(answer.getQuality()).get("solvability");
            if (solvability == null || !solvability.isObject()) {
                return null;
            }
            JsonNode solvable = solvability.get("solvable");
            if (solvable == null || solvable.isNull()) {
                return null;
            }
            JsonNode reason = solvability.get("reason");
            List<String> tried = new ArrayList<>();
            JsonNode approaches = solvability.get("triedApproaches");
            if (approaches != null && approaches.isArray()) {
                approaches.forEach(item -> tried.add(item.asString()));
            }
            JsonNode answerText = solvability.get("answer");
            return new SolvabilityChecker.SolvabilityResult(solvable.asBoolean(),
                    reason == null || reason.isNull() ? null : reason.asString(), tried,
                    answerText == null || answerText.isNull() ? null : answerText.asString());
        } catch (RuntimeException e) {
            log.debug("解析 quality.solvability 失败 id={} err={}", answer.getId(), e.toString());
            return null;
        }
    }

    private Long readLong(String json, String field) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            var node = jsonMapper.readTree(json).get(field);
            return node == null || node.isNull() ? null : node.asLong();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * A135（v1.38）：两条答案规则任一 fail，即视为「答案不可信」。
     * 只看这两条（不牵连 confidence / solutionDepth 等既有规则），语义上它们专门描述答案本身。
     */
    private static boolean answerGateFailed(GateService.GateResult gate) {
        for (GateService.GateRule rule : gate.report()) {
            boolean answerRule = "finalAnswerWellFormed".equals(rule.rule())
                    || "answerBodyConsistency".equals(rule.rule());
            if (answerRule && "fail".equals(rule.result())) {
                return true;
            }
        }
        return false;
    }

    private String writeJson(Object value) {
        try {
            return jsonMapper.writeValueAsString(value);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}