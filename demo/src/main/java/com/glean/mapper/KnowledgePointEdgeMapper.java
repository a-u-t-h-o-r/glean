package com.glean.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** knowledge_point_edge 只有两列关系，不做实体，直接读边。 */
public interface KnowledgePointEdgeMapper {

    @Select("SELECT to_id FROM knowledge_point_edge WHERE from_id = #{id} AND relation = 'PREREQ'")
    List<Long> prereqIds(@Param("id") Long id);

    @Select("SELECT to_id FROM knowledge_point_edge WHERE from_id = #{id} AND relation = 'RELATED'")
    List<Long> relatedIds(@Param("id") Long id);
}