package com.homecare.controller.agreement;

import com.homecare.common.api.ApiResponse;
import com.homecare.domain.agreement.M4Exception;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 把 M4 业务异常映射为统一信封；14003 等错误在 data 中携带冲突日期明细。 */
@RestControllerAdvice(assignableTypes = M4Controller.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class M4ExceptionHandler {

    @ExceptionHandler(M4Exception.class)
    public ResponseEntity<ApiResponse<Object>> handle(M4Exception exception) {
        return ResponseEntity.status(exception.status())
                .body(ApiResponse.of(exception.code(), exception.getMessage(), exception.data()));
    }
}
