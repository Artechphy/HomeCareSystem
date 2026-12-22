package com.homecare.m3.domain;

import com.homecare.core.contract.visit.VisitTypes.Item;
import com.homecare.core.contract.visit.VisitTypes.Visit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.stream.Collectors;

/**
 * Visit 规范载荷与 SHA-256 摘要，与 02-cross-module-flows.md 及数据库种子的算法保持一致：
 * UTF-8 无空白 JSON 数组，字段顺序固定，服务按 serviceId 升序，分钟为整数。
 */
public final class PayloadHasher {
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private PayloadHasher() {}

    public static String canonical(Visit visit) {
        String items = visit.items().stream()
                .map(PayloadHasher::item)
                .collect(Collectors.joining(",", "[", "]"));
        return "[" + quote(visit.key().sourceType().name())
                + "," + quote(visit.sourceId())
                + "," + quote(visit.key().visitId())
                + "," + (visit.planId() == null ? "null" : quote(visit.planId()))
                + "," + quote(visit.elderId())
                + "," + quote(visit.workerId())
                + "," + quote(visit.window().serviceDate().toString())
                + "," + quote(visit.window().startTime().format(HH_MM))
                + "," + quote(visit.window().endTime().format(HH_MM))
                + "," + items
                + "]";
    }

    public static String hash(Visit visit) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical(visit).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static String item(Item item) {
        return "[" + quote(item.serviceId()) + "," + item.minutes() + "]";
    }

    private static String quote(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}