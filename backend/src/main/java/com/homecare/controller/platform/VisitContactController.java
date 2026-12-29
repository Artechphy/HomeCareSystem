package com.homecare.controller.platform;

import com.homecare.auth.RequireActiveUser;
import com.homecare.auth.RequireRole;
import com.homecare.auth.RoleCode;
import com.homecare.common.api.ApiResponse;
import com.homecare.contract.visit.VisitContactFacade;
import com.homecare.contract.visit.VisitTypes.Contact;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * M1 受限上门资料接口（OpenAPI: GET /api/m1/orders/{orderId}/contact）。
 * 强制响应 Cache-Control: no-store，仅返回必要住址与联系电话。
 */
@RestController
@RequestMapping("/api/m1/orders")
public class VisitContactController {
    private final VisitContactFacade contacts;

    public VisitContactController(VisitContactFacade contacts) {
        this.contacts = contacts;
    }

    @RequireRole(RoleCode.WORKER)
    @RequireActiveUser
    @GetMapping("/{orderId}/contact")
    public ResponseEntity<ApiResponse<Contact>> contact(@PathVariable String orderId) {
        Contact data = contacts.requireForCurrentWorker(orderId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(data));
    }
}
