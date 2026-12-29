package com.homecare.common.api;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    INVALID_REQUEST(10001, HttpStatus.BAD_REQUEST, "请求参数不合法"),
    UNAUTHENTICATED(10002, HttpStatus.UNAUTHORIZED, "请登录或重新登录"),
    FORBIDDEN(10003, HttpStatus.FORBIDDEN, "无权执行该操作"),
    NOT_FOUND(10004, HttpStatus.NOT_FOUND, "资源不存在"),
    USER_PAUSED(10005, HttpStatus.FORBIDDEN, "账号已暂停"),
    INTERNAL_ERROR(10500, HttpStatus.INTERNAL_SERVER_ERROR, "服务暂时不可用");

    private final int code;
    private final HttpStatus status;
    private final String message;

    ErrorCode(int code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }

    public int code() { return code; }
    public HttpStatus status() { return status; }
    public String message() { return message; }
}
