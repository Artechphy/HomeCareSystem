package com.homecare.controller.platform;

import com.homecare.common.api.ApiResponse;
import com.homecare.auth.RequireRole;
import com.homecare.auth.RoleCode;
import com.homecare.service.platform.AdminOverviewService;
import com.homecare.service.platform.AdminOverviewService.Overview;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/m1/admin/overview")
@RequireRole(RoleCode.ADMIN)
public class AdminOverviewController {
    private final AdminOverviewService administration;

    public AdminOverviewController(AdminOverviewService administration) {
        this.administration = administration;
    }

    @GetMapping
    public ApiResponse<Overview> overview() {
        return ApiResponse.ok(administration.overview());
    }
}
