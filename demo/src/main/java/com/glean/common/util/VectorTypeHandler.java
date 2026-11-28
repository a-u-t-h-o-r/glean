package com.glean.common.util;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.StringJoiner;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * pgvector 读写：Java 侧统一持有 float[]，DB 侧是 vector(N)。
 * 写入用 setObject(i, "[0.1,0.2,...]", Types.OTHER) —— pgvector 的输入函数接受文本字面量，
 * Types.OTHER 让驱动按「未知类型」下发，由 PostgreSQL 依目标列解析为 vector。
 * （postgresql 依赖是 runtime scope，编译期拿不到 PGobject，与 JsonbTypeHandler 同一处理方式。）
 */
public class VectorTypeHandler extends BaseTypeHandler<float[]> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, float[] parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setObject(i, toLiteral(parameter), Types.OTHER);
    }

    @Override
    public float[] getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public float[] getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public float[] getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    /** float[] -> "[1.0,2.0]" */
    public static String toLiteral(float[] vector) {
        StringJoiner joiner = new StringJoiner(",", "[", "]");
        for (float value : vector) {
            joiner.add(Float.toString(value));
        }
        return joiner.toString();
    }

    /** "[1.0,2.0]" -> float[]；NULL 或空数组回 null */
    public static float[] parse(String literal) {
        if (literal == null || literal.isEmpty() || "[]".equals(literal)) {
            return null;
        }
        String body = literal;
        if (body.charAt(0) == '[') {
            body = body.substring(1, body.length() - 1);
        }
        String[] parts = body.split(",");
        float[] vector = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            vector[i] = Float.parseFloat(parts[i].trim());
        }
        return vector;
    }
}