package com.homecare.controller.dispatch;

import com.homecare.common.api.ApiResponse;
import com.homecare.domain.dispatch.M2Exception;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 把 M2 业务码映射到标准 HTTP 状态（04-backend-design.md 错误表），
 * 同时保持领域异常类不依赖 Spring。
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = M2Controller.class)
public class M2ExceptionHandler {

    @ExceptionHandler(M2Exception.class)
    public ResponseEntity<ApiResponse<Void>> handle(M2Exception ex) {
        HttpStatus status = switch (ex.code()) {
            case 12001 -> HttpStatus.BAD_REQUEST;   // 窗口/项目/时长无效
            case 12002 -> HttpStatus.NOT_FOUND;     // 预约不存在
            default -> HttpStatus.CONFLICT;          // 12003~12007 冲突/状态不允许
        };
        return ResponseEntity.status(status)
                .body(ApiResponse.of(ex.code(), ex.getMessage(), null));
    }
}
