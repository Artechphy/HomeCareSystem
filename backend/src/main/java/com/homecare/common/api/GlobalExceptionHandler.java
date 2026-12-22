package com.homecare.common.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> business(BusinessException exception) {
        return ResponseEntity.status(exception.status())
                .body(ApiResponse.of(exception.code(), exception.getMessage(), null));
    }

    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> validation() {
        return ResponseEntity.badRequest().body(error(ErrorCode.INVALID_REQUEST));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> unexpected(Exception exception) {
        LOG.error("Unhandled request failure, traceId={}", TraceIdFilter.currentTraceId(), exception);
        return ResponseEntity.internalServerError().body(error(ErrorCode.INTERNAL_ERROR));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ErrorCode code;
        if (status.is5xxServerError()) {
            LOG.error("MVC request failure, traceId={}", TraceIdFilter.currentTraceId(), exception);
            code = ErrorCode.INTERNAL_ERROR;
        } else if (status.value() == HttpStatus.NOT_FOUND.value()) {
            code = ErrorCode.NOT_FOUND;
        } else {
            code = ErrorCode.INVALID_REQUEST;
        }
        return super.handleExceptionInternal(exception, error(code), headers, status, request);
    }

    private static ApiResponse<Void> error(ErrorCode code) {
        return ApiResponse.of(code.code(), code.message(), null);
    }
}
