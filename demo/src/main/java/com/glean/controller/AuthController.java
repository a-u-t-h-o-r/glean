package com.glean.controller;

import java.time.Duration;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.common.ratelimit.RateLimiter;
import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.AuthResponse;
import com.glean.domain.dto.LoginRequest;
import com.glean.domain.dto.LogoutRequest;
import com.glean.domain.dto.MeResponse;
import com.glean.domain.dto.RefreshRequest;
import com.glean.domain.dto.RefreshResponse;
import com.glean.domain.dto.RegisterRequest;
import com.glean.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** 5 个认证端点（api-spec §5.1）。 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Duration ONE_MINUTE = Duration.ofMinutes(1);
    private static final int LOGIN_LIMIT_PER_MINUTE = 5;

    private final AuthService authService;
    private final RateLimiter rateLimiter;

    public AuthController(AuthService authService, RateLimiter rateLimiter) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest) {
        String key = "login:" + clientIp(servletRequest);
        if (!rateLimiter.tryAcquire(key, LOGIN_LIMIT_PER_MINUTE, ONE_MINUTE)) {
            throw new GleanException(ErrorCode.RATE_LIMITED,
                    Map.of("retryAfter", rateLimiter.retryAfterSeconds(key, ONE_MINUTE)));
        }
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<RefreshResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestBody(required = false) LogoutRequest request) {
        authService.logout(CurrentUser.id(), request == null ? null : request.refreshToken());
    }

    @GetMapping("/me")
    public ResponseEntity<MeResponse> me() {
        return ResponseEntity.ok(authService.me(CurrentUser.id()));
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
