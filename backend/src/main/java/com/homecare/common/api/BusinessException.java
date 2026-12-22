package com.homecare.common.api;

import org.springframework.http.HttpStatus;

public class BusinessException extends RuntimeException {
    private final int code;
    private final HttpStatus status;

    public BusinessException(ErrorCode error) {
        this(error.code(), error.status(), error.message());
    }

    public BusinessException(int code, HttpStatus status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public int code() { return code; }
    public HttpStatus status() { return status; }
}
