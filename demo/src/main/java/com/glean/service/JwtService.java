package com.glean.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.config.GleanProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * JWT（HS256，nimbus-jose-jwt）：access 2h、refresh 为不透明随机串且库里只存 sha256。
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GleanProperties props;
    private final byte[] secret;
    private final MACSigner signer;
    private final MACVerifier verifier;

    public JwtService(GleanProperties props) {
        this.props = props;
        String configured = props.getJwt().getSecret();
        if (configured == null || configured.getBytes(StandardCharsets.UTF_8).length < 32) {
            // 启动即失败：JWT_SECRET 必须 ≥32 字节（backend-questions-answers-001 Q3）
            throw new IllegalStateException("glean.jwt.secret 必须至少 32 字节，请设置 JWT_SECRET");
        }
        this.secret = configured.getBytes(StandardCharsets.UTF_8);
        try {
            this.signer = new MACSigner(secret);
            this.verifier = new MACVerifier(secret);
        } catch (JOSEException e) {
            throw new IllegalStateException("无法初始化 JWT 签名器", e);
        }
    }

    public long accessTtlSeconds() {
        return props.getJwt().getAccessTtl().toSeconds();
    }

    public Duration refreshTtl() {
        return props.getJwt().getRefreshTtl();
    }

    /** 签发 access token：sub=userId、iss=glean、iat、exp、typ=access。 */
    public String issueAccessToken(Long userId) {
        Instant now = Instant.now();
        Instant exp = now.plus(props.getJwt().getAccessTtl());
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(String.valueOf(userId))
                .issuer(props.getJwt().getIssuer())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(exp))
                .claim("typ", "access")
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            jwt.sign(signer);
        } catch (JOSEException e) {
            throw new GleanException(ErrorCode.INTERNAL_ERROR, "签发令牌失败", null);
        }
        return jwt.serialize();
    }

    /** 校验 access token，返回 userId。非法/缺失 → 1001，过期 → 1002。 */
    public Long verifyAccessToken(String token) {
        SignedJWT jwt;
        try {
            jwt = SignedJWT.parse(token);
        } catch (Exception e) {
            throw new GleanException(ErrorCode.UNAUTHENTICATED);
        }
        try {
            if (!jwt.verify(verifier)) {
                throw new GleanException(ErrorCode.UNAUTHENTICATED);
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            Date exp = claims.getExpirationTime();
            if (exp == null || exp.toInstant().isBefore(Instant.now())) {
                throw new GleanException(ErrorCode.ACCESS_TOKEN_EXPIRED);
            }
            if (!"access".equals(claims.getStringClaim("typ"))) {
                throw new GleanException(ErrorCode.UNAUTHENTICATED);
            }
            return Long.valueOf(claims.getSubject());
        } catch (GleanException e) {
            throw e;
        } catch (Exception e) {
            throw new GleanException(ErrorCode.UNAUTHENTICATED);
        }
    }

    /** 新的 refresh 明文（只在响应里出现一次）。 */
    public String newRefreshToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String sha256(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            log.error("SHA-256 unavailable", e);
            throw new GleanException(ErrorCode.INTERNAL_ERROR, null, null);
        }
    }
}
