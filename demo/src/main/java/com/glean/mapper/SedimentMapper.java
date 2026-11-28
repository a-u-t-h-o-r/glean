package com.glean.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.glean.domain.entity.Sediment;

public interface SedimentMapper extends BaseMapper<Sediment> {

    /** 相近题：向量 ANN（未生成 embedding 的行已被 WHERE 过滤），api-spec §5.5。 */
    @Select("""
            SELECT id, stem_md AS stemMd, 1 - (embedding <=> #{vec}::vector) AS similarity
            FROM sediment
            WHERE user_id = #{userId} AND id <> #{id} AND deleted_at IS NULL AND embedding IS NOT NULL
            ORDER BY embedding <=> #{vec}::vector
            LIMIT #{limit}
            """)
    List<SimilarRow> similar(@Param("userId") Long userId, @Param("id") Long id,
            @Param("vec") String vec, @Param("limit") int limit);
}