package com.glean.common.error;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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

import jakarta.servlet.http.HttpServletResponse;

import tools.jackson.databind.ObjectMapper;

/**
 * 全局异常 → 统一错误包（api-spec §2.4 / §7，backend-guide §14）。
 * 禁止裸 500 文本：除 SSE 断流外一律返回 {code,message,details,traceId} + X-Trace-Id。
 *
 * <p>A126：SSE 端点（`POST /api/sessions/{id}/messages`、`POST /api/questions/{id}/solve`）
 * 的客户端只发 `Accept: text/event-stream`。若仍让 Spring 做内容协商，`ApiError` 没有可写的
 * 消息转换器 → `HttpMediaTypeNotAcceptableException` → 容器兜成 **500 空体**，
 * 违反 api-spec §6.4「首字节前的业务异常必须落成普通 4xx + JSON」。
 * 故此处**完全绕开内容协商**：显式设置 `application/json` 并用 `ObjectMapper` 直接写出。</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ObjectMapper objectMapper;

    public GlobalExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @ExceptionHandler(GleanException.class)
    public void handleGlean(GleanException ex, HttpServletResponse response) {
        ErrorCode code = ex.errorCode();
        log.debug("business error code={} path-detail={} traceId={}", code.code(), ex.getMessage(),
                TraceIdFilter.currentTraceId());
        write(response, code.httpStatus().value(), code.code(), ex.getMessage(), ex.details());
    }

    /**
     * 未映射的路径 → 404 GLEAN-2006，不要落到兜底 9002。
     * Boot 4 对静态资源未命中抛 NoResourceFoundException；旧式 NoHandlerFoundException 一并兜住。
     */
    @ExceptionHandler({ org.springframework.web.servlet.resource.NoResourceFoundException.class,
            org.springframework.web.servlet.NoHandlerFoundException.class })
    public void handleNotFound(Exception ex, HttpServletResponse response) {
        log.debug("no mapping traceId={} path={}", TraceIdFilter.currentTraceId(), ex.getMessage());
        ErrorCode code = ErrorCode.NOT_FOUND;
        write(response, code.httpStatus().value(), code.code(), "资源不存在", null);
    }

    /** @Valid 校验失败 → 9001 + details.fields（字段名 → 错误提示）。 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public void handleValidation(MethodArgumentNotValidException ex, HttpServletResponse response) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        ex.getBindingResult().getGlobalErrors()
                .forEach(error -> fields.putIfAbsent(error.getObjectName(), error.getDefaultMessage()));
        write(response, ErrorCode.VALIDATION_FAILED, Map.of("fields", fields));
    }

    /** 路径变量/查询参数类型不对（如 /api/cards/undefined）→ 9001 而不是兜底 9002。 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public void handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletResponse response) {
        log.debug("type mismatch: {}", ex.getMessage());
        write(response, ErrorCode.VALIDATION_FAILED,
                Map.of("fields", Map.of(ex.getName(), "参数类型不正确")));
    }

    @ExceptionHandler({ HttpMessageNotReadableException.class, MissingServletRequestPartException.class,
            MissingServletRequestParameterException.class, IllegalArgumentException.class })
    public void handleBadRequest(Exception ex, HttpServletResponse response) {
        log.debug("bad request: {}", ex.getMessage());
        write(response, ErrorCode.VALIDATION_FAILED, null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public void handleTooLarge(MaxUploadSizeExceededException ex, HttpServletResponse response) {
        write(response, ErrorCode.IMAGE_TOO_LARGE, null);
    }

    /** SSE 客户端断开：ServletResponse 已失效，吞掉只记 debug（api-spec §6.5）。 */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncAborted(AsyncRequestNotUsableException ex) {
        log.debug("client aborted the response stream: {}", ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public void handleUnexpected(Exception ex, HttpServletResponse response) {
        log.error("unexpected error traceId={}", TraceIdFilter.currentTraceId(), ex);
        ErrorCode code = ErrorCode.INTERNAL_ERROR;
        write(response, code.httpStatus().value(), code.code(), code.message(), null);
    }

    // ------------------------------------------------------------------ 写出

    private void write(HttpServletResponse response, ErrorCode code, Object details) {
        write(response, code.httpStatus().value(), code.code(), code.message(), details);
    }

    /**
     * 绕开内容协商，直接按 JSON 写出统一错误包。
     *
     * <p>SSE 请求（`Accept: text/event-stream`）在此路径上也能拿到 4xx + JSON；
     * 响应已提交（流已开始）时不再写，避免把帧流写坏。</p>
     */
    private void write(HttpServletResponse response, int status, String code, String message, Object details) {
        if (response.isCommitted()) {
            log.debug("response already committed, skip error body code={}", code);
            return;
        }
        String traceId = TraceIdFilter.currentTraceId();
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.setHeader(TraceIdFilter.HEADER, traceId);
        if (details instanceof Map<?, ?> map && map.get("retryAfter") instanceof Number seconds) {
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(seconds.longValue()));
        }
        try {
            objectMapper.writeValue(response.getOutputStream(),
                    new ApiError(code, message, details, traceId));
        } catch (IOException e) {
            // 客户端已断开（含 SSE abort）：只记 debug，绝不抛回容器造成二次错误日志
            log.debug("write error body failed code={} traceId={} reason={}", code, traceId, e.getMessage());
        }
    }

}
