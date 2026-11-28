package com.glean.common.error;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.glean.common.web.TraceIdFilter;

/**
 * 全局异常 → 统一错误包（api-spec §2.4 / §7，backend-guide §14）。
 * 禁止裸 500 文本：除 SSE 断流外一律返回 {code,message,details,traceId} + X-Trace-Id。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(GleanException.class)
    public ResponseEntity<ApiError> handleGlean(GleanException ex) {
        ErrorCode code = ex.errorCode();
        String traceId = TraceIdFilter.currentTraceId();
        log.debug("business error code={} path-detail={} traceId={}", code.code(), ex.getMessage(), traceId);

        HttpHeaders headers = new HttpHeaders();
        Object details = ex.details();
        if (details instanceof Map<?, ?> map && map.get("retryAfter") instanceof Number seconds) {
            headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(seconds.longValue()));
        }
        return new ResponseEntity<>(new ApiError(code.code(), ex.getMessage(), details, traceId),
                headers, code.httpStatus());
    }

    /** @Valid 校验失败 → 9001 + details.fields（字段名 → 错误提示）。 */
    /**
     * 未映射的路径（含 M1 范围外的 /api/meta/enums 等）→ 404 GLEAN-2006，不要落到兜底 9002。
     * Boot 4 对静态资源未命中抛 NoResourceFoundException；旧式 NoHandlerFoundException 一并兜住。
     */
    @ExceptionHandler({ org.springframework.web.servlet.resource.NoResourceFoundException.class,
            org.springframework.web.servlet.NoHandlerFoundException.class })
    public ResponseEntity<ApiError> handleNotFound(Exception ex) {
        String traceId = TraceIdFilter.currentTraceId();
        log.debug("no mapping traceId={} path={}", traceId, ex.getMessage());
        ErrorCode code = ErrorCode.NOT_FOUND;
        return ResponseEntity.status(code.httpStatus())
                .body(new ApiError(code.code(), "资源不存在", null, traceId));
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        ex.getBindingResult().getGlobalErrors()
                .forEach(error -> fields.putIfAbsent(error.getObjectName(), error.getDefaultMessage()));
        return body(ErrorCode.VALIDATION_FAILED, Map.of("fields", fields));
    }

    /** 路径变量/查询参数类型不对（如 /api/cards/undefined）→ 9001 而不是兜底 9002。 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.debug("type mismatch: {}", ex.getMessage());
        return body(ErrorCode.VALIDATION_FAILED, Map.of("fields", Map.of(ex.getName(), "参数类型不正确")));
    }
    @ExceptionHandler({ HttpMessageNotReadableException.class, MissingServletRequestPartException.class,
            MissingServletRequestParameterException.class, IllegalArgumentException.class })
    public ResponseEntity<ApiError> handleBadRequest(Exception ex) {
        log.debug("bad request: {}", ex.getMessage());
        return body(ErrorCode.VALIDATION_FAILED, null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleTooLarge(MaxUploadSizeExceededException ex) {
        return body(ErrorCode.IMAGE_TOO_LARGE, null);
    }

    /** SSE 客户端断开：ServletResponse 已失效，吞掉只记 debug（api-spec §6.5）。 */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncAborted(AsyncRequestNotUsableException ex) {
        log.debug("client aborted the response stream: {}", ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex) {
        String traceId = TraceIdFilter.currentTraceId();
        log.error("unexpected error traceId={}", traceId, ex);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.httpStatus())
                .header(TraceIdFilter.HEADER, traceId)
                .body(new ApiError(ErrorCode.INTERNAL_ERROR.code(), ErrorCode.INTERNAL_ERROR.message(), null, traceId));
    }

    private ResponseEntity<ApiError> body(ErrorCode code, Object details) {
        String traceId = TraceIdFilter.currentTraceId();
        return ResponseEntity.status(code.httpStatus())
                .header(TraceIdFilter.HEADER, traceId)
                .body(new ApiError(code.code(), code.message(), details, traceId));
    }
}
