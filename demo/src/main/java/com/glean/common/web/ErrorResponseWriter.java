package com.glean.common.web;

import java.io.IOException;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import com.glean.common.error.ApiError;
import com.glean.common.error.ErrorCode;

import jakarta.servlet.http.HttpServletResponse;

import tools.jackson.databind.ObjectMapper;

/**
 * Security 过滤链里（早于 DispatcherServlet）出现的错误也必须走统一错误包，不能是裸 401 文本。
 */
@Component
public class ErrorResponseWriter {

    private final ObjectMapper objectMapper;

    public ErrorResponseWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        String traceId = TraceIdFilter.currentTraceId();
        response.setStatus(errorCode.httpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.setHeader(TraceIdFilter.HEADER, traceId);
        objectMapper.writeValue(response.getOutputStream(),
                new ApiError(errorCode.code(), errorCode.message(), null, traceId));
    }
}
