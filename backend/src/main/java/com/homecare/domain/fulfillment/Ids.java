package com.homecare.domain.fulfillment;

import java.util.UUID;

/** 生成稳定不透明字符串主键（不超过 32 字符）。演示种子沿用 O1/F1/E1/T1 形式，新记录使用前缀加随机十六进制。 */
public final class Ids {
    private Ids() {}

    public static String next(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }

    public static String orderId() {
        return next("O");
    }

    public static String recordId() {
        return next("F");
    }

    public static String eventId() {
        return next("E");
    }

    public static String caseId() {
        return next("K");
    }
}