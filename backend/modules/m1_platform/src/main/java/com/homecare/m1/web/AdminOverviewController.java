package com.homecare.m1.web;

import com.homecare.core.api.ApiResponse;
import com.homecare.core.auth.RequireRole;
import com.homecare.core.auth.RoleCode;
import com.homecare.m1.service.AdminOverviewService;
import com.homecare.m1.service.AdminOverviewService.Overview;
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
