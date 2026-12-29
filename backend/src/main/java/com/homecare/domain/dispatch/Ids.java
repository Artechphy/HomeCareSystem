package com.homecare.domain.dispatch;

import java.util.concurrent.atomic.AtomicLong;

/** 稳定、可复现的本地 ID 生成；真实部署时由数据库序列或雪花算法替换。 */
public final class Ids {
    private Ids() {}
    private static final AtomicLong SEQ = new AtomicLong(1);

    public static String reservation() { return "R-" + next(); }
    public static String assignment() { return "A-" + next(); }
    public static String slot() { return "S-" + next(); }
    public static String settlement() { return "B-" + next(); }

    /** Spring 启动时按数据库中已存在的最大编号推进序列，避免进程重启后主键复用。 */
    public static void seedAbove(long existingMax) {
        if (existingMax >= SEQ.get()) SEQ.set(existingMax + 1);
    }

    private static String next() { return String.format("%08d", SEQ.getAndIncrement()); }
}
