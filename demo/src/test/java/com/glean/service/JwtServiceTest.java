package com.glean.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.config.GleanProperties;

/**
 * backend-guide §16.5（鉴权部分）+ 契约「无/非法 token → 1001，过期 → 1002」。
 */
class JwtServiceTest {

    private static GleanProperties props(String secret, Duration accessTtl) {
        GleanProperties p = new GleanProperties();
        p.getJwt().setSecret(secret);
        p.getJwt().setAccessTtl(accessTtl);
        return p;
    }

    private static final String SECRET = "glean-test-secret-0123456789abcdef";

    @Test
    void issuesAndVerifiesAccessToken() {
        JwtService jwt = new JwtService(props(SECRET, Duration.ofHours(2)));
        String token = jwt.issueAccessToken(42L);
        assertThat(token).isNotBlank();
        assertThat(jwt.verifyAccessToken(token)).isEqualTo(42L);
        assertThat(jwt.accessTtlSeconds()).isEqualTo(7200L);
    }

    @Test
    void rejectsTamperedTokenAsUnauthenticated() {
        JwtService jwt = new JwtService(props(SECRET, Duration.ofHours(2)));
        String token = jwt.issueAccessToken(7L);
        String tampered = token.substring(0, token.length() - 3) + "abc";
        assertThatThrownBy(() -> jwt.verifyAccessToken(tampered))
                .isInstanceOf(GleanException.class)
                .extracting(e -> ((GleanException) e).errorCode())
                .isEqualTo(ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void rejectsTokenSignedWithAnotherSecret() {
        JwtService issuer = new JwtService(props("another-secret-0123456789abcdef-xyz", Duration.ofHours(2)));
        JwtService verifier = new JwtService(props(SECRET, Duration.ofHours(2)));
        String token = issuer.issueAccessToken(9L);
        assertThatThrownBy(() -> verifier.verifyAccessToken(token))
                .isInstanceOf(GleanException.class)
                .extracting(e -> ((GleanException) e).errorCode())
                .isEqualTo(ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void expiredTokenMapsTo1002() throws InterruptedException {
        JwtService jwt = new JwtService(props(SECRET, Duration.ofSeconds(0)));
        String token = jwt.issueAccessToken(11L);
        Thread.sleep(1200);
        assertThatThrownBy(() -> jwt.verifyAccessToken(token))
                .isInstanceOf(GleanException.class)
                .extracting(e -> ((GleanException) e).errorCode())
                .isEqualTo(ErrorCode.ACCESS_TOKEN_EXPIRED);
    }

    @Test
    void refusesSecretShorterThan32Bytes() {
        assertThatThrownBy(() -> new JwtService(props("too-short", Duration.ofHours(2))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refreshTokensAreRandomAndHashedDeterministically() {
        JwtService jwt = new JwtService(props(SECRET, Duration.ofHours(2)));
        String a = jwt.newRefreshToken();
        String b = jwt.newRefreshToken();
        assertThat(a).isNotEqualTo(b);
        assertThat(jwt.sha256(a)).hasSize(64).isEqualTo(jwt.sha256(a));
        assertThat(jwt.sha256(a)).isNotEqualTo(jwt.sha256(b));
        assertThat(jwt.sha256(a).getBytes(StandardCharsets.UTF_8)).hasSize(64);
    }
}
