package com.glean.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.glean.config.GleanProperties;
import com.glean.domain.entity.Subject;
import com.glean.mapper.SubjectMapper;

/**
 * A123（api-spec v1.29）：按题面关键词推断学科。
 *
 * <p>规则（口径 68 要求可算覆盖率）：关键词表走配置 {@code glean.ai.subject-keywords}，命中**唯一**
 * 学科且该学科在词表内为 {@code ACTIVE} → 写入 {@code question.subject}；未命中或命中多学科 →
 * **保持原值不动**并打 WARN；每次判定都打一行计数日志（命中/未命中各一条可用 grep 统计）。</p>
 */
@Service
public class SubjectResolver {

    private static final Logger log = LoggerFactory.getLogger(SubjectResolver.class);

    private final GleanProperties props;

    private final SubjectMapper subjectMapper;

    private final AtomicLong hits = new AtomicLong();

    private final AtomicLong misses = new AtomicLong();

    public SubjectResolver(GleanProperties props, SubjectMapper subjectMapper) {
        this.props = props;
        this.subjectMapper = subjectMapper;
    }

    /**
     * @param stemMd 题面
     * @return 唯一命中的 ACTIVE 学科 code；未命中/多命中/词表不可用 → {@code null}（调用方保持原值）
     */
    public String resolve(String stemMd) {
        if (stemMd == null || stemMd.isBlank()) {
            return null;
        }
        Map<String, List<String>> keywords = props.getAi().getSubjectKeywords();
        if (keywords == null || keywords.isEmpty()) {
            return null;
        }
        Set<String> matched = matchedSubjects(keywords, stemMd);
        if (matched.size() != 1) {
            misses.incrementAndGet();
            log.info("subject resolve miss: matched={} hits={} misses={}", matched,
                    hits.get(), misses.get());
            if (matched.size() > 1) {
                log.warn("subject resolve ambiguous: matched={}，保持原值", matched);
            }
            return null;
        }
        String code = matched.iterator().next();
        Subject subject = subjectMapper.selectOne(new LambdaQueryWrapper<Subject>()
                .eq(Subject::getCode, code)
                .last("limit 1"));
        if (!isActiveSubject(subject)) {
            misses.incrementAndGet();
            log.warn("subject resolve rejected: code={} 不在词表或非 ACTIVE，保持原值", code);
            log.info("subject resolve miss: matched={} hits={} misses={}", matched, hits.get(), misses.get());
            return null;
        }
        hits.incrementAndGet();
        log.info("subject resolve hit: code={} keywordMatched=true hits={} misses={}", code,
                hits.get(), misses.get());
        return code;
    }

    /** 关键词命中集合（纯函数，便于单测）：按配置词表逐条 `contains`，命中即记该学科。 */
    public static Set<String> matchedSubjects(Map<String, List<String>> keywords, String stemMd) {
        Set<String> matched = new LinkedHashSet<>();
        if (stemMd == null || stemMd.isBlank() || keywords == null || keywords.isEmpty()) {
            return matched;
        }
        for (Map.Entry<String, List<String>> entry : keywords.entrySet()) {
            for (String keyword : entry.getValue()) {
                if (keyword != null && !keyword.isBlank() && stemMd.contains(keyword)) {
                    matched.add(entry.getKey());
                    break;
                }
            }
        }
        return matched;
    }

    /** 只有词表里存在且 ACTIVE 的学科才可以改写题目学科。 */
    public static boolean isActiveSubject(Subject subject) {
        return subject != null && "ACTIVE".equals(subject.getStatus());
    }

    /** 当前计数（供探针/自证读取）。 */
    public List<Long> counters() {
        List<Long> values = new ArrayList<>();
        values.add(hits.get());
        values.add(misses.get());
        return values;
    }
}
