package com.homecare.controller.platform;

import com.homecare.common.api.ApiResponse;
import com.homecare.common.api.PageResult;
import com.homecare.auth.AuthContext;
import com.homecare.auth.PermissionCode;
import com.homecare.auth.RequireActiveUser;
import com.homecare.auth.RequireAuth;
import com.homecare.auth.RequirePermission;
import com.homecare.auth.RoleCode;
import com.homecare.contract.M1PlatformFacade;
import com.homecare.contract.ServiceItemDto;
import com.homecare.contract.UserSummaryDto;
import com.homecare.service.platform.CatalogService;
import com.homecare.service.platform.CatalogService.ServiceInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/m1/services")
public class ServiceController {
    private final CatalogService services;
    private final M1PlatformFacade platform;

    public ServiceController(CatalogService services, M1PlatformFacade platform) {
        this.services = services;
        this.platform = platform;
    }

    @RequirePermission(PermissionCode.M1_SERVICE_READ)
    @GetMapping
    public ApiResponse<PageResult<ServiceItemDto>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(required = false) @Size(max = 200) String keyword,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        Boolean activeFilter = isActive;
        if (AuthContext.requireCurrentUser().role() == RoleCode.ELDER) {
            activeFilter = Boolean.TRUE;
        }
        return ApiResponse.ok(services.list(category, activeFilter, keyword, page, pageSize));
    }

    @RequirePermission(PermissionCode.M1_SERVICE_READ)
    @GetMapping("/{serviceId}")
    public ApiResponse<ServiceItemDto> detail(@PathVariable String serviceId) {
        return ApiResponse.ok(services.require(serviceId));
    }

    @RequirePermission(PermissionCode.M1_SERVICE_WRITE)
    @RequireActiveUser
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ServiceItemDto> create(@RequestBody @Valid ServiceInput input) {
        return ApiResponse.ok(services.create(input));
    }

    @RequirePermission(PermissionCode.M1_SERVICE_WRITE)
    @RequireActiveUser
    @PutMapping("/{serviceId}")
    public ApiResponse<ServiceItemDto> update(@PathVariable String serviceId, @RequestBody @Valid ServiceInput input) {
        return ApiResponse.ok(services.update(serviceId, input));
    }

    @RequirePermission(PermissionCode.M1_SERVICE_WRITE)
    @RequireActiveUser
    @PatchMapping("/{serviceId}/status")
    public ApiResponse<ServiceItemDto> setStatus(@PathVariable String serviceId, @RequestBody @Valid StatusInput input) {
        return ApiResponse.ok(services.setActive(serviceId, input.isActive()));
    }

    @RequireAuth
    @GetMapping("/{serviceId}/workers")
    public ApiResponse<List<UserSummaryDto>> workers(@PathVariable String serviceId) {
        services.require(serviceId);
        return ApiResponse.ok(platform.listActiveWorkersByServiceId(serviceId));
    }

    public record StatusInput(@NotNull Boolean isActive) {}
}
