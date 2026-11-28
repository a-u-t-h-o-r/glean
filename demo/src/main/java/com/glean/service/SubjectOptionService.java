package com.glean.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.glean.domain.dto.SubjectOptionResponse;
import com.glean.domain.entity.Subject;
import com.glean.mapper.SubjectMapper;

/**
 * A122（api-spec v1.29 §5.9）：{@code GET /api/meta/subjects} —— 建页与「改学科」下拉用的学科词表。
 *
 * <p>与 §5.10 的管理端点区别：本服务只读、只返回 {@code ACTIVE}、**不需要 ADMIN**。
 * {@code questionCount} 按公共题库统计（含 {@code is_active=true} 的公共题），与契约示例
 * （MATH 40 / NETWORK 0）一致；管理端点里的「题量」才统计全库 {@code question} 表。</p>
 */
@Service
public class SubjectOptionService {

    private final SubjectMapper subjectMapper;

    private final JdbcTemplate jdbc;

    public SubjectOptionService(SubjectMapper subjectMapper, JdbcTemplate jdbc) {
        this.subjectMapper = subjectMapper;
        this.jdbc = jdbc;
    }

    public List<SubjectOptionResponse> activeSubjects() {
        List<Subject> rows = subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                .eq(Subject::getStatus, "ACTIVE")
                .orderByAsc(Subject::getSortOrder)
                .orderByAsc(Subject::getCode));
        Map<String, Long> publicCounts = publicQuestionCounts();
        List<SubjectOptionResponse> options = new ArrayList<>();
        for (Subject subject : rows) {
            options.add(new SubjectOptionResponse(subject.getCode(), subject.getLabel(),
                    publicCounts.getOrDefault(subject.getCode(), 0L).intValue(),
                    subject.getSortOrder() == null ? 0 : subject.getSortOrder()));
        }
        return options;
    }

    private Map<String, Long> publicQuestionCounts() {
        Map<String, Long> counts = new HashMap<>();
        jdbc.query("SELECT subject, count(*) AS c FROM public_question WHERE is_active = true GROUP BY subject",
                rs -> {
                    counts.put(rs.getString("subject"), rs.getLong("c"));
                });
        return counts;
    }
}
