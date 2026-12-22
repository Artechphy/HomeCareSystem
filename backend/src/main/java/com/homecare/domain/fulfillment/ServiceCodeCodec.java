package com.homecare.domain.fulfillment;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * 短期服务码：随机六位数字串（保留前导零），工单绑定的 HMAC-SHA256 摘要。
 * 明文仅出现在签发响应中，不写日志、列表或错误信息（ADR-004）。
 */
public final class ServiceCodeCodec {
    public static final int CODE_TTL_MINUTES = 10;
    public static final int ISSUE_EARLY_MINUTES = 15;
    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final int CODE_LENGTH = 6;

    private static final String ALGORITHM = "HmacSHA256";
    private static final int BOUND = 1_000_000;

    private final SecretKeySpec secret;
    private final SecureRandom random = new SecureRandom();

    public ServiceCodeCodec(String configuredSecret) {
        byte[] key;
        if (configuredSecret == null || configuredSecret.isBlank()) {
            key = new byte[32];
            random.nextBytes(key);
        } else {
            key = configuredSecret.getBytes(StandardCharsets.UTF_8);
            if (key.length < 16) {
                throw new IllegalArgumentException("HOMECARE_M3_CODE_SECRET must contain at least 16 UTF-8 bytes");
            }
        }
        this.secret = new SecretKeySpec(key, ALGORITHM);
    }

    public String nextCode() {
        return String.format("%0" + CODE_LENGTH + "d", random.nextInt(BOUND));
    }

    public String digest(String orderId, String code) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(secret);
            return HexFormat.of().formatHex(mac.doFinal((orderId + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC unavailable", exception);
        }
    }

    public boolean matches(String orderId, String code, String expectedDigest) {
        if (code == null || expectedDigest == null) {
            return false;
        }
        try {
            byte[] expected = HexFormat.of().parseHex(expectedDigest);
            return MessageDigest.isEqual(expected, HexFormat.of().parseHex(digest(orderId, code)));
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }
}