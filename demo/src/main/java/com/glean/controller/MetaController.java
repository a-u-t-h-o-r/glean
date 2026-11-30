package com.glean.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.glean.domain.dto.SubjectOptionResponse;
import com.glean.service.SubjectOptionService;

/**
 * 枚举自检端点（api-spec §5.9 GET /api/meta/enums，公开）。
 *
 * <p>键名与 api-spec §4 一致，值为字面量数组；另外附 {@code labels} 给前端直接取中文文案
 * （agent-todos-003 A24 要求语义化枚举），不改变既有键的含义。
 */
@RestController
@RequestMapping("/api/meta")
public class MetaController {

    private static final Map<String, List<String>> ENUMS = new LinkedHashMap<>();

    private static final Map<String, Map<String, String>> LABELS = new LinkedHashMap<>();

    private final SubjectOptionService subjectOptionService;

    public MetaController(SubjectOptionService subjectOptionService) {
        this.subjectOptionService = subjectOptionService;
    }

    static {

        ENUMS.put("pageStatus", List.of("parsed", "needs_review"));
        ENUMS.put("pageSource", List.of("PASTE", "UPLOAD", "CAPTURE"));
        // A130：与 api-spec §4.1 逐字一致，含 v1.16 新增的 invalid（题面作废）
        ENUMS.put("solveState", List.of("pending", "running", "done", "skipped", "failed", "invalid"));
        ENUMS.put("solveStyle", List.of("step_by_step"));
        ENUMS.put("questionSource", List.of("AUTO_SPLIT", "MANUAL_CROP", "MANUAL_SPLIT"));
        ENUMS.put("mergeStrategy", List.of("concat"));
        ENUMS.put("fileKind", List.of("page", "crop"));
        ENUMS.put("sessionMode", List.of("SOLVE", "FOLLOWUP", "CHAT"));
        ENUMS.put("messageRole", List.of("USER", "ASSISTANT", "SYSTEM"));
        ENUMS.put("messageStatus", List.of("streaming", "done", "failed", "clarify"));
        ENUMS.put("intent", List.of("NEW_SOLVE", "FOLLOWUP", "REVIEW", "CHAT"));
        ENUMS.put("sedimentStatus", List.of("draft", "pending", "confirmed"));
        ENUMS.put("errorCauseSource", List.of("SYSTEM_GUESS", "USER_EDIT"));
        ENUMS.put("cardRole", List.of("TYPICAL", "DETAIL"));
        // A130 / A135：与 api-spec §3.7 / §5.9 一致 —— 4 条常驻 + 6 条可选（条件不成立时整条不出现）
        ENUMS.put("gateRule", List.of("confidence", "solutionDepth", "methodPresent", "errorCauseEvidence",
                "solvability", "answerUniqueness", "answerOptionConsistency", "noSolutionClaim",
                "finalAnswerWellFormed", "answerBodyConsistency"));
        ENUMS.put("reviewResult", List.of("AGAIN", "HARD", "GOOD", "EASY"));
        ENUMS.put("jobType", List.of("SEDIMENT_EXTRACT", "EMBED_BACKFILL"));
        ENUMS.put("jobStatus", List.of("queued", "running", "done", "failed"));
        ENUMS.put("llmPurpose", List.of("VISION", "SPLIT", "SOLVE", "FOLLOWUP", "SEDIMENT", "SELFCHECK",
                "KEYWORD", "EMBED"));


        LABELS.put("mastery", Map.of("0", "陌生", "1", "听过", "2", "会做", "3", "熟练"));
        LABELS.put("sedimentStatus", Map.of("draft", "待定", "pending", "待确认", "confirmed", "已入库"));
    }

    /**
     * A129（api-spec v1.33 §5.9）：`subject` 与 `labels.subject` 必须由学科词表生成
     * （只含 `ACTIVE`、按 `sortOrder`），其余枚举仍为静态字面量；端点保持 `permitAll`。
     */
    @GetMapping("/enums")
    public Map<String, Object> enums() {
        List<SubjectOptionResponse> subjects = subjectOptionService.activeSubjects();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("subject", subjects.stream().map(SubjectOptionResponse::code).toList());
        ENUMS.forEach((key, value) -> body.putIfAbsent(key, value));

        Map<String, Map<String, String>> labels = new LinkedHashMap<>(LABELS);
        Map<String, String> subjectLabels = new LinkedHashMap<>();
        for (SubjectOptionResponse subject : subjects) {
            subjectLabels.put(subject.code(), subject.label());
        }
        labels.put("subject", subjectLabels);
        body.put("labels", labels);
        return body;
    }

    /**
     * A122（api-spec v1.29 §5.9）：学科词表下拉。**普通用户端点**（不要挂 `/api/admin/**`），
     * 只返回 `ACTIVE`、按 `sortOrder` 升序。
     */
    @GetMapping("/subjects")
    public java.util.List<SubjectOptionResponse> subjects() {
        return subjectOptionService.activeSubjects();
    }
}