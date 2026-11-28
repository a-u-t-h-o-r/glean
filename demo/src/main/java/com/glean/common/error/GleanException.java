package com.glean.common.error;

import java.util.Map;

/**
 * 业务异常基类：默认 message 取自 {@link ErrorCode}，可覆盖；details 只允许契约约定的 6 个键
 * （replayed / expired / suggest / retryAfter / reason / fields），由抛出方以 Map 传入。
 */
public class GleanException extends RuntimeException {

    private final ErrorCode errorCode;
    private final transient Object details;

    public GleanException(ErrorCode errorCode) {
        this(errorCode, errorCode.message(), null);
    }

    public GleanException(ErrorCode errorCode, Object details) {
        this(errorCode, errorCode.message(), details);
    }

    public GleanException(ErrorCode errorCode, String message, Object details) {
        super(message == null ? errorCode.message() : message);
        this.errorCode = errorCode;
        this.details = details;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public Object details() {
        return details;
    }

    // ---------------------------------------------------------------- 便捷构造

    public static GleanException of(ErrorCode code) {
        return new GleanException(code);
    }

    public static GleanException notFound() {
        return new GleanException(ErrorCode.NOT_FOUND);
    }

    public static GleanException forbidden() {
        return new GleanException(ErrorCode.FORBIDDEN);
    }

    public static GleanException withDetail(ErrorCode code, String key, Object value) {
        return new GleanException(code, Map.of(key, value));
    }

    public static GleanException reason(ErrorCode code, String reason) {
        return new GleanException(code, Map.of("reason", reason));
    }
}
