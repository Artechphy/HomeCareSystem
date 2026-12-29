package com.homecare.domain.agreement;

import org.springframework.http.HttpStatus;

/** M4 业务异常：携带错误码、HTTP 状态与可选校验明细（如排期冲突日期），由 M4ExceptionHandler 输出统一信封。 */
public class M4Exception extends RuntimeException {
    private final int code;
    private final HttpStatus status;
    private final Object data;

    public M4Exception(int code, HttpStatus status, String message, Object data) {
        super(message);
        this.code = code;
        this.status = status;
        this.data = data;
    }

    public int code() { return code; }
    public HttpStatus status() { return status; }
    public Object data() { return data; }
}
