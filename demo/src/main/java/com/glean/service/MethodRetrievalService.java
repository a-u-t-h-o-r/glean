package com.glean.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.glean.mapper.MethodCandidateRow;
import com.glean.mapper.PublicQuestionMapper;

/**
 * A59 方法层前置闸门：公共库方法覆盖率 + 取数。
 * 本轮**不注入提示词**（那是 A60，等覆盖率数字确认后再做）；只负责
 * ① 打覆盖率日志并在 <50% 时 WARN；② 给定学科取 1~2 条方法非空的公共题，打出「注入了哪两条（id + code）」。
 */
@Service
public class MethodRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(MethodRetrievalService.class);

    /** A59：覆盖率低于该比例就不做 A60，先让公共库补 method_md。 */
    private static final double MIN_COVERAGE_PCT = 50.0;

    private final PublicQuestionMapper publicQuestionMapper;

    public MethodRetrievalService(PublicQuestionMapper publicQuestionMapper) {
        this.publicQuestionMapper = publicQuestionMapper;
    }

    public record Coverage(int withMethod, int total, double percent) {
    }

    public record Retrieval(List<MethodCandidateRow> candidates, int withMethod, int total, double percent) {

        /** 日志用：`id:code` 串。 */
        public String describe() {
            List<String> parts = new ArrayList<>();
            for (MethodCandidateRow row : candidates) {
                parts.add(row.id() + ":" + row.code());
            }
            return parts.toString();
        }
    }

    public Coverage coverage() {
        Map<String, Object> row = publicQuestionMapper.selectMethodCoverage();
        int withMethod = asInt(row == null ? null : row.get("with_method"));
        int total = asInt(row == null ? null : row.get("total"));
        double percent = total == 0 ? 0.0 : Math.round(1000.0 * withMethod / total) / 10.0;
        return new Coverage(withMethod, total, percent);
    }

    /**
     * 取 1~2 条参考方法。学科为空按 MATH 取；取不到返回空列表（调用方整段省略即可）。
     * 日志是 A59 的唯一判据：`method retrieval subject=MATH injected=[12:MATH.LIMIT,13:MATH.CALC]`。
     */
    public Retrieval retrieve(String subject, int limit) {
        String normalized = subject == null || subject.isBlank() ? "MATH" : subject;
        Coverage coverage = coverage();
        if (coverage.percent() < MIN_COVERAGE_PCT) {
            log.warn("公共库方法覆盖率偏低 withMethod={} total={} pct={}%（<{}%），先补 method_md 再考虑注入",
                    coverage.withMethod(), coverage.total(), coverage.percent(), MIN_COVERAGE_PCT);
        }
        List<MethodCandidateRow> candidates = publicQuestionMapper.selectMethodCandidates(normalized,
                limit <= 0 ? 2 : limit);
        Retrieval retrieval = new Retrieval(candidates, coverage.withMethod(), coverage.total(), coverage.percent());
        if (candidates.isEmpty()) {
            log.info("method retrieval subject={} injected=[] (无方法非空的公共题)", normalized);
        } else {
            log.info("method retrieval subject={} injected={} pct={}%", normalized, retrieval.describe(),
                    coverage.percent());
        }
        return retrieval;
    }

    private static int asInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0;
    }
}
