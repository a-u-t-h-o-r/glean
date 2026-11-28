package com.glean.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.glean.domain.entity.KnowledgePoint;

public interface KnowledgePointMapper extends BaseMapper<KnowledgePoint> {

    /**
     * A34 知识点对齐：命中 {@code name} 或 {@code aliases} 里的任一项（等值、忽略大小写），不做包含匹配。
     *
     * <p>V5 种子里 level-3 的 {@code name} 是复合长名（如「复合与隐函数求导」），口语短名（「链式法则」）
     * 只存在于 {@code aliases}；P4 输出的 {@code knowledgePointNames} 是短名，只匹配 name 会几乎全落空。
     *
     * @param subject 学科过滤，null 表示不限学科
     * @param term    归一化后的词（调用方已 trim）
     * @return 命中的知识点 id，未命中返回 null
     */
    @Select("""
            SELECT id FROM knowledge_point
            WHERE is_active = true
              AND (#{subject} IS NULL OR subject = #{subject})
              AND (
                    lower(name) = lower(#{term})
                 OR EXISTS (
                      SELECT 1 FROM jsonb_array_elements_text(aliases) AS a
                      WHERE lower(a) = lower(#{term})
                    )
                  )
            ORDER BY level DESC
            LIMIT 1
            """)
    Long selectIdByTerm(@Param("subject") String subject, @Param("term") String term);
}
