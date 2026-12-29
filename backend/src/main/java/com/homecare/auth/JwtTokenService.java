package com.homecare.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.homecare.common.api.ApiResponse;
import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Map;

@Service
public class JwtTokenService {
    private static final String ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private static final String HEADER = ENCODER.encodeToString(
            "{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.US_ASCII));

    private final ObjectMapper json;
    private final SecretKeySpec secret;
    private final Duration ttl;
    private final Clock clock;

    @Autowired
    public JwtTokenService(ObjectMapper json, @Value("${homecare.auth.jwt-secret}") String configuredSecret,
                           @Value("${homecare.auth.jwt-ttl}") Duration ttl) {
        this(json, configuredSecret, ttl, Clock.systemUTC());
    }

    JwtTokenService(ObjectMapper json, String configuredSecret, Duration ttl, Clock clock) {
        byte[] key = configuredSecret.getBytes(StandardCharsets.UTF_8);
        if (configuredSecret.isBlank()) {
            key = new byte[32];
            new SecureRandom().nextBytes(key);
        } else if (key.length < 32) {
            throw new IllegalArgumentException("HOMECARE_JWT_SECRET must contain at least 32 UTF-8 bytes");
        }
        if (ttl.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new IllegalArgumentException("HOMECARE_JWT_TTL must be at least one second");
        }
        this.json = json;
        this.secret = new SecretKeySpec(key, ALGORITHM);
        this.ttl = ttl;
        this.clock = clock;
    }

    public IssuedToken issue(UserPrincipal principal) {
        long expirySeconds = clock.instant().plus(ttl).getEpochSecond();
        try {
            byte[] payload = json.writeValueAsBytes(Map.of("userId", principal.userId(),
                    "role", principal.role().name(), "exp", expirySeconds));
            String content = HEADER + "." + ENCODER.encodeToString(payload);
            return new IssuedToken(content + "." + ENCODER.encodeToString(sign(content)),
                    Instant.ofEpochSecond(expirySeconds).atOffset(ApiResponse.BUSINESS_OFFSET));
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot serialize token claims", exception);
        }
    }

    public TokenIdentity verify(String token) {
        if (token == null || token.length() > 2048) {
            throw invalidToken();
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3 || !HEADER.equals(parts[0])) {
            throw invalidToken();
        }

        try {
            byte[] signature = DECODER.decode(parts[2]);
            if (!MessageDigest.isEqual(sign(parts[0] + "." + parts[1]), signature)
                    || !ENCODER.encodeToString(signature).equals(parts[2])) {
                throw invalidToken();
            }

            JsonNode payload = json.readTree(DECODER.decode(parts[1]));
            if (payload == null || !payload.isObject()) {
                throw invalidToken();
            }
            JsonNode expiry = payload.path("exp");
            String userId = payload.path("userId").textValue();
            String role = payload.path("role").textValue();
            if (!expiry.isIntegralNumber() || !expiry.canConvertToLong()
                    || expiry.longValue() <= clock.instant().getEpochSecond()
                    || userId == null || userId.isBlank() || userId.length() > 32 || role == null) {
                throw invalidToken();
            }
            return new TokenIdentity(userId, RoleCode.valueOf(role));
        } catch (IOException | IllegalArgumentException exception) {
            throw invalidToken();
        }
    }

    private byte[] sign(String content) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(secret);
            return mac.doFinal(content.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC signing unavailable", exception);
        }
    }

    private static BusinessException invalidToken() {
        return new BusinessException(ErrorCode.UNAUTHENTICATED);
    }

    public record IssuedToken(String token, OffsetDateTime expiresAt) {}
    public record TokenIdentity(String userId, RoleCode role) {}
}
