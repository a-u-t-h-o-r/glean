package com.glean.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.domain.dto.admin.AdminSubjectResponse;
import com.glean.domain.entity.Subject;
import com.glean.mapper.SubjectMapper;

/**
 * A96：学科词表的管理客户端点（activate / disable / merge / 列表）。
 * 纪律：模型造的词只能落 PENDING，只有管理员能 ACTIVE/停用/合并（口径 83）。
 */
@Service
public class AdminSubjectService {

    private final SubjectMapper subjectMapper;
    private final JdbcTemplate jdbc;

    public AdminSubjectService(SubjectMapper subjectMapper, JdbcTemplate jdbc) {
        this.subjectMapper = subjectMapper;
        this.jdbc = jdbc;
    }

    public AdminSubjectResponse.ListResponse list(String status) {
        var wrapper = Wrappers.<Subject>lambdaQuery();
        if (status != null && !status.isBlank() && !"all".equalsIgnoreCase(status)) {
            wrapper.eq(Subject::getStatus, status.trim().toUpperCase());
        }
        wrapper.orderByAsc(Subject::getSortOrder).orderByAsc(Subject::getCode);
        List<Subject> rows = subjectMapper.selectList(wrapper);

        Map<String, Long> questionCounts = counts("question");
        Map<String, Long> sedimentCounts = counts("sediment");

        List<AdminSubjectResponse> items = new ArrayList<>();
        for (Subject s : rows) {
            items.add(new AdminSubjectResponse(
                    s.getCode(),
                    s.getLabel(),
                    s.getOrigin(),
                    s.getStatus(),
                    s.getSortOrder(),
                    questionCounts.getOrDefault(s.getCode(), 0L),
                    sedimentCounts.getOrDefault(s.getCode(), 0L),
                    s.getCreatedAt()));
        }
        return new AdminSubjectResponse.ListResponse(items, items.size());
    }

    public AdminSubjectResponse activate(String code) {
        return changeStatus(code, "ACTIVE");
    }

    public AdminSubjectResponse disable(String code) {
        return changeStatus(code, "DISABLED");
    }

    private AdminSubjectResponse changeStatus(String code, String status) {
        Subject subject = load(code);
        subject.setStatus(status);
        subjectMapper.updateById(subject);
        return one(subject);
    }

    /**
     * 把 code 并入 into：改写历史 question/sediment 的 subject，再把被并项标 DISABLED（历史可追溯）。
     */
    @Transactional
    public AdminSubjectResponse.MergeResponse merge(String code, String into) {
        if (into == null || into.isBlank()) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("into", "目标 code 必填")));
        }
        String target = into.trim().toUpperCase();
        if (target.equals(code)) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("into", "不能并入自身")));
        }
        load(code);
        Subject targetSubject = load(target);
        // 契约 v1.26：并入目标必须 ACTIVE，否则 GLEAN-2009（避免把历史题改到已停用的 code 上）
        if (!"ACTIVE".equals(targetSubject.getStatus())) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                    Map.of("reason", "并入目标 " + target + " 当前状态为 " + targetSubject.getStatus()
                            + "，仅可并入 ACTIVE 学科"));
        }

        long questions = jdbc.update("UPDATE question SET subject = ? WHERE subject = ?", target, code);
        long sediments = jdbc.update("UPDATE sediment SET subject = ? WHERE subject = ?", target, code);

        Subject source = load(code);
        source.setStatus("DISABLED");
        subjectMapper.updateById(source);

        return new AdminSubjectResponse.MergeResponse(code, "DISABLED", target, questions, sediments);
    }

    private Subject load(String code) {
        String key = code == null ? "" : code.trim().toUpperCase();
        Subject subject = subjectMapper.selectById(key);
        if (subject == null) {
            throw new GleanException(ErrorCode.NOT_FOUND, Map.of("subjectCode", key));
        }
        return subject;
    }

    private AdminSubjectResponse one(Subject s) {
        Map<String, Long> questions = counts("question");
        Map<String, Long> sediments = counts("sediment");
        return new AdminSubjectResponse(s.getCode(), s.getLabel(), s.getOrigin(), s.getStatus(),
                s.getSortOrder(),
                questions.getOrDefault(s.getCode(), 0L),
                sediments.getOrDefault(s.getCode(), 0L),
                s.getCreatedAt());
    }

    private Map<String, Long> counts(String table) {
        Map<String, Long> result = new java.util.HashMap<>();
        jdbc.query("SELECT subject, count(*) AS c FROM " + table + " GROUP BY subject",
                rs -> {
                    result.put(rs.getString("subject"), rs.getLong("c"));
                });
        return result;
    }
}