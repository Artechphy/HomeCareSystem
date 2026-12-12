package com.homecare.m2.domain;

/** M2 业务异常，携带 ADR/契约约定的业务错误码（12000-12999）。 */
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
