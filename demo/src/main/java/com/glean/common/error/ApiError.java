package com.glean.common.error;

/**
 * 统一错误包（api-spec §2.4）：键固定为 code / message / details / traceId，缺一不可（null 也下发）。
 */
public record ApiError(String code, String message, Object details, String traceId) {

    public static ApiError of(ErrorCode errorCode, Object details, String traceId) {
        return new ApiError(errorCode.code(), errorCode.message(), details, traceId);
    }
}
