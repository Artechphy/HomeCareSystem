package com.homecare.controller.platform;

import com.homecare.auth.AuthContext;
import com.homecare.auth.PermissionCode;
import com.homecare.auth.RequireAuth;
import com.homecare.auth.RequirePermission;
import com.homecare.common.api.ApiResponse;
import com.homecare.common.api.PageResult;
import com.homecare.contract.SettlementRecordDto;
import com.homecare.contract.SettlementRecordDto.SettlementStatus;
import com.homecare.service.platform.SettlementReadService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * M1 两轨账单统一只读查询接口（OpenAPI: GET /api/m1/settlements）。
 */
@Validated
@RestController
@RequestMapping("/api/m1/settlements")
public class SettlementController {
    private final SettlementReadService settlements;

    public SettlementController(SettlementReadService settlements) {
        this.settlements = settlements;
    }

    @RequireAuth
    @RequirePermission(PermissionCode.SHARED_SETTLEMENT_READ)
    @GetMapping
    public ApiResponse<PageResult<SettlementRecordDto>> list(
            @RequestParam(required = false) SettlementStatus status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return ApiResponse.ok(settlements.query(AuthContext.requireCurrentUser(), status, page, pageSize));
    }
}
