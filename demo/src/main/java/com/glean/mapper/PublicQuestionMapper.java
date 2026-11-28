package com.glean.mapper;

import java.util.List;
import java.util.Map;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.glean.domain.entity.PublicQuestion;

public interface PublicQuestionMapper extends BaseMapper<PublicQuestion> {

    /**
     * A59 取数：给定学科，取方法非空且出处可信（verified 优先，其次 assumed）的公共题 1~N 条，并关联知识点 code。
     * A60 才会把结果注入提示词；本轮只用于覆盖率与「注入了哪两条」日志。
     */
    @Select("""
            SELECT pq.id AS id, kp.code AS code, pq.method_md AS methodMd, pq.pitfalls_md AS pitfallsMd
            FROM public_question pq
            JOIN knowledge_point kp ON kp.id = pq.knowledge_point_id AND kp.is_active
            WHERE pq.is_active
              AND pq.subject = #{subject}
              AND pq.method_md IS NOT NULL AND btrim(pq.method_md) <> ''
              AND coalesce(pq.provenance->>'verifiedBy', 'assumed') IN ('assumed', 'verified')
            ORDER BY CASE WHEN coalesce(pq.provenance->>'verifiedBy', 'assumed') = 'verified' THEN 0 ELSE 1 END,
                     pq.id
            LIMIT #{limit}
            """)
    List<MethodCandidateRow> selectMethodCandidates(@Param("subject") String subject, @Param("limit") int limit);

    /** A59 覆盖率：方法非空题数 / 在册公共题数。 */
    @Select("""
            SELECT count(*) FILTER (WHERE method_md IS NOT NULL AND btrim(method_md) <> '') AS with_method,
                   count(*) AS total
            FROM public_question
            WHERE is_active
            """)
    Map<String, Object> selectMethodCoverage();
}
