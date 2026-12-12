package com.homecare.m2.domain;

import java.util.concurrent.atomic.AtomicLong;

/** 稳定、可复现的本地 ID 生成；真实部署时由数据库序列或雪花算法替换。 */
public final class Ids {
    private Ids() {}
    private static final AtomicLong SEQ = new AtomicLong(1);

    public static String reservation() { return "R-" + next(); }
    public static String assignment() { return "A-" + next(); }
    public static String slot() { return "S-" + next(); }
    public static String settlement() { return "B-" + next(); }

    private static String next() { return String.format("%08d", SEQ.getAndIncrement()); }
}
