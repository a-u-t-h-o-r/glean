package com.glean.service;

import java.time.OffsetDateTime;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.domain.dto.AuthResponse;
import com.glean.domain.dto.LoginRequest;
import com.glean.domain.dto.MeResponse;
import com.glean.domain.dto.RefreshRequest;
import com.glean.domain.dto.RefreshResponse;
import com.glean.domain.dto.RegisterRequest;
import com.glean.domain.entity.AppUser;
import com.glean.domain.entity.RefreshToken;
import com.glean.mapper.AppUserMapper;
import com.glean.mapper.RefreshTokenMapper;

import tools.jackson.databind.ObjectMapper;

/**
 * 认证（api-spec §5.1 / backend-guide §10）：refresh 一次性轮换、盗用检测吊销全部、凭据错误统一 1003。
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final AppUserMapper userMapper;
    private final RefreshTokenMapper refreshTokenMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    public AuthService(AppUserMapper userMapper, RefreshTokenMapper refreshTokenMapper,
            PasswordEncoder passwordEncoder, JwtService jwtService, ObjectMapper objectMapper) {
        this.userMapper = userMapper;
        this.refreshTokenMapper = refreshTokenMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String username = request.username().trim();
        if (findByUsername(username) != null) {
            throw new GleanException(ErrorCode.USERNAME_TAKEN);
        }
        AppUser user = new AppUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName() == null || request.displayName().isBlank()
                ? username
                : request.displayName().trim());
        user.setProfileCompleted(false);
        try {
            userMapper.insert(user);
        } catch (DataIntegrityViolationException e) {
            // ux_app_user_username(lower(username)) 撞车
            throw new GleanException(ErrorCode.USERNAME_TAKEN);
        }
        String refresh = issueRefreshToken(user.getId(), null);
        return new AuthResponse(user.getId(), user.getUsername(), user.getDisplayName(),
                jwtService.issueAccessToken(user.getId()), refresh, jwtService.accessTtlSeconds());
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        AppUser user = findByUsername(request.username().trim());
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            // 不区分用户不存在 / 密码错误
            throw new GleanException(ErrorCode.BAD_CREDENTIALS);
        }
        String refresh = issueRefreshToken(user.getId(), null);
        return new AuthResponse(user.getId(), user.getUsername(), user.getDisplayName(),
                jwtService.issueAccessToken(user.getId()), refresh, jwtService.accessTtlSeconds());
    }

    @Transactional
    public RefreshResponse refresh(RefreshRequest request) {
        String hash = jwtService.sha256(request.refreshToken());
        RefreshToken stored = refreshTokenMapper.selectOne(
                Wrappers.<RefreshToken>lambdaQuery().eq(RefreshToken::getTokenHash, hash));
        if (stored == null) {
            throw new GleanException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        if (stored.getRevokedAt() != null) {
            // 盗用检测：收到已轮换的 refresh → 吊销该用户全部未过期 refresh
            log.warn("refresh token reuse detected userId={}", stored.getUserId());
            revokeAll(stored.getUserId());
            throw new GleanException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        if (stored.getExpiresAt().isBefore(OffsetDateTime.now())) {
            throw new GleanException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        stored.setRevokedAt(OffsetDateTime.now());
        refreshTokenMapper.updateById(stored);
        String fresh = issueRefreshToken(stored.getUserId(), stored.getId());
        return new RefreshResponse(jwtService.issueAccessToken(stored.getUserId()), fresh,
                jwtService.accessTtlSeconds());
    }

    @Transactional
    public void logout(Long userId, String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            revokeAll(userId);
            return;
        }
        String hash = jwtService.sha256(refreshToken);
        RefreshToken stored = refreshTokenMapper.selectOne(Wrappers.<RefreshToken>lambdaQuery()
                .eq(RefreshToken::getTokenHash, hash)
                .eq(RefreshToken::getUserId, userId));
        if (stored == null || stored.getRevokedAt() != null) {
            return;
        }
        stored.setRevokedAt(OffsetDateTime.now());
        refreshTokenMapper.updateById(stored);
    }

    @Transactional(readOnly = true)
    public MeResponse me(Long userId) {
        AppUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new GleanException(ErrorCode.UNAUTHENTICATED);
        }
        return new MeResponse(user.getId(), user.getUsername(), user.getDisplayName(),
                parseJson(user.getProfile()), user.getProfileCompleted(), user.getCreatedAt(),
                normalizeRole(user.getRole()));
    }

    // ------------------------------------------------------------------ 内部

    /** A113：role 读库，缺失/异常一律回落 USER（值域只有 USER/ADMIN）。 */
    private static String normalizeRole(String raw) {
        return "ADMIN".equalsIgnoreCase(raw) ? "ADMIN" : "USER";
    }

    private AppUser findByUsername(String username) {
        String lowered = username.toLowerCase(Locale.ROOT);
        return userMapper.selectOne(Wrappers.<AppUser>lambdaQuery()
                .apply("lower(username) = {0}", lowered)
                .last("limit 1"));
    }

    private String issueRefreshToken(Long userId, Long rotatedFrom) {
        String raw = jwtService.newRefreshToken();
        RefreshToken row = new RefreshToken();
        row.setUserId(userId);
        row.setTokenHash(jwtService.sha256(raw));
        row.setExpiresAt(OffsetDateTime.now().plus(jwtService.refreshTtl()));
        row.setRotatedFrom(rotatedFrom);
        refreshTokenMapper.insert(row);
        return raw;
    }

    private void revokeAll(Long userId) {
        RefreshToken patch = new RefreshToken();
        patch.setRevokedAt(OffsetDateTime.now());
        refreshTokenMapper.update(patch, Wrappers.<RefreshToken>lambdaUpdate()
                .eq(RefreshToken::getUserId, userId)
                .isNull(RefreshToken::getRevokedAt));
    }

    private tools.jackson.databind.JsonNode parseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }
}
