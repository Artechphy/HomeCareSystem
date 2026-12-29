package com.homecare.domain.agreement;

import org.springframework.http.HttpStatus;

/** M4 长期合同与周期薪资业务错误码（14000-14999），与共享规范及 04-backend-design 错误表一致。 */
public enum M4Error {
    CONTRACT_NOT_FOUND(14001, HttpStatus.NOT_FOUND, "合同或变更不存在"),
    STATE_CONFLICT(14002, HttpStatus.CONFLICT, "合同状态、版本或表决冲突"),
    SCHEDULE_CONFLICT(14003, HttpStatus.CONFLICT, "排期冲突，未生效"),
    INVALID_TERMS(14004, HttpStatus.BAD_REQUEST, "非法周期、条款或零发生项"),
    PAYROLL_CONFLICT(14005, HttpStatus.CONFLICT, "薪资周期未结束、存在未决事项或账单不可复核");

    private final int code;
    private final HttpStatus status;
    private final String message;

    M4Error(int code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }

    public int code() { return code; }
    public HttpStatus status() { return status; }
    public String message() { return message; }

    public M4Exception exception() {
        return new M4Exception(code, status, message, null);
    }

    public M4Exception exception(String detail) {
        return new M4Exception(code, status, detail == null || detail.isBlank() ? message : detail, null);
    }

    public M4Exception withData(Object data) {
        return new M4Exception(code, status, message, data);
    }
}
