package com.glean.common.util;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * jsonb 读写：Java 侧统一持有原始 JSON 字符串（不做二次序列化）。
 * 写入用 setObject(i, value, Types.OTHER) 让 PostgreSQL 按目标列的 jsonb 类型解析，
 * 否则会报 "column is of type jsonb but expression is of type character varying"。
 * （postgresql 依赖是 runtime scope，编译期拿不到 PGobject，故用 Types.OTHER 而非 PGobject。）
 */
public class JsonbTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setObject(i, parameter, Types.OTHER);
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return rs.getString(columnName);
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return rs.getString(columnIndex);
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return cs.getString(columnIndex);
    }
}
