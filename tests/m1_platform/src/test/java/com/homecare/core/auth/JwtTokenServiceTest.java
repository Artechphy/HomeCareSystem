package com.homecare.core.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.homecare.core.api.BusinessException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenServiceTest {
    private static final String SECRET = "only-used-in-m1-jwt-tests-32-bytes";
    private static final Instant NOW = Instant.parse("2026-12-10T02:00:00Z");
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final UserPrincipal PRINCIPAL = new UserPrincipal("U-ELDER-01", RoleCode.ELDER, UserStatus.ACTIVE);

    @Test
    void signsAndVerifiesWithExpiryAndBusinessOffset() {
        JwtTokenService tokens = tokensAt(NOW);
        JwtTokenService.IssuedToken issued = tokens.issue(PRINCIPAL);

        assertThat(issued.expiresAt().toInstant()).isEqualTo(NOW.plus(TTL));
        assertThat(issued.expiresAt().getOffset()).isEqualTo(ZoneOffset.ofHours(8));
        assertThat(tokens.verify(issued.token())).isEqualTo(
                new JwtTokenService.TokenIdentity(PRINCIPAL.userId(), PRINCIPAL.role()));
    }

    @Test
    void rejectsModifiedSignaturesAndExpiredTokens() {
        String token = tokensAt(NOW).issue(PRINCIPAL).token();
        int signatureStart = token.lastIndexOf('.') + 1;
        char replacement = token.charAt(signatureStart) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, signatureStart) + replacement + token.substring(signatureStart + 1);

        assertUnauthorized(tokensAt(NOW), tampered);
        assertUnauthorized(tokensAt(NOW.plus(TTL)), token);
        assertUnauthorized(tokensAt(NOW), "invalid.token");
        assertUnauthorized(tokensAt(NOW), null);
    }

    private static JwtTokenService tokensAt(Instant instant) {
        return new JwtTokenService(new ObjectMapper(), SECRET, TTL, Clock.fixed(instant, ZoneOffset.UTC));
    }

    private static void assertUnauthorized(JwtTokenService tokens, String token) {
        assertThatThrownBy(() -> tokens.verify(token)).isInstanceOfSatisfying(BusinessException.class, error -> {
            assertThat(error.code()).isEqualTo(10002);
            assertThat(error.status().value()).isEqualTo(401);
        });
    }
}
