package com.homecare.domain.dispatch;

/**
 * M2 业务异常，携带 ADR/契约约定的业务错误码（12000-12999）。
 *
 * <p>保持纯 JDK 依赖（不继承 core/Spring 异常），使领域内核可在无 Spring 环境下
 * 独立编译与回归。HTTP 状态映射由 web 层的 M2ExceptionHandler 完成。</p>
 *
 * <p>getMessage() 为纯业务码字符串，兼容既有领域测试对拒绝码的断言。</p>
 */
public class M2Exception extends RuntimeException {
    private final int code;

    public M2Exception(int code) {
        super(String.valueOf(code));
        this.code = code;
    }

    public M2Exception(int code, String message) {
        super(String.valueOf(code) + ":" + message);
        this.code = code;
    }

    public int code() { return code; }
}
