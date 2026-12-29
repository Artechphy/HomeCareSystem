package com.homecare.domain.agreement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.UUID;

/** M4 标识生成：ID 不超过 32 字符；发生项 visitId 由 (planId,serviceDate) 确定，重试可复用。 */
public final class Ids {
    private Ids() {}

    public static String contractId() { return random("C", 16); }

    public static String planId() { return random("P", 16); }

    public static String changeId() { return random("H", 16); }

    public static String settlementId() { return random("B", 16); }

    public static String adjustmentId() { return random("A", 16); }

    /** 发生项稳定标识：同一条款版本同一天只对应一个 visitId。 */
    public static String occurrenceVisitId(String planId, LocalDate serviceDate) {
        return "V" + sha256Hex(planId + "|" + serviceDate).substring(0, 16);
    }

    /** 只读预览使用的临时发生标识，不写入数据库。 */
    public static String previewVisitId(String seed, LocalDate serviceDate) {
        return "PV" + sha256Hex(seed + "|" + serviceDate).substring(0, 14);
    }

    private static String random(String prefix, int hexLength) {
        String hex = UUID.randomUUID().toString().replace("-", "");
        return prefix + hex.substring(0, Math.min(hexLength, hex.length()));
    }

    public static String sha256Hex(String input) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    /** 统一金额为两位小数（元）。 */
    public static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }
}
