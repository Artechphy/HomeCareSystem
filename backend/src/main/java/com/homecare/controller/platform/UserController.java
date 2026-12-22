package com.homecare.controller.platform;

import com.homecare.common.api.ApiResponse;
import com.homecare.common.api.PageResult;
import com.homecare.auth.*;
import com.homecare.contract.UserSummaryDto;
import com.homecare.service.platform.UserDirectory;
import com.homecare.service.platform.UserDirectory.ProfileInput;
import com.homecare.service.platform.UserDirectory.UserProfile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/m1/users")
public class UserController {
    private final UserDirectory users;

    public UserController(UserDirectory users) {
        this.users = users;
    }

    @RequirePermission(PermissionCode.M1_USER_READ)
    @GetMapping
    public ApiResponse<PageResult<UserSummaryDto>> list(
            @RequestParam(required = false) RoleCode role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return ApiResponse.ok(users.list(role, status, page, pageSize));
    }

    @RequireAuth
    @GetMapping("/{userId}")
    public ApiResponse<UserProfile> detail(@PathVariable String userId) {
        return ApiResponse.ok(users.readProfile(AuthContext.requireCurrentUser(), userId));
    }

    @RequireAuth
    @RequireActiveUser
    @PutMapping("/me/profile")
    public ApiResponse<UserProfile> updateProfile(@RequestBody @Valid ProfileInput input) {
        return ApiResponse.ok(users.updateProfile(AuthContext.requireCurrentUser(), input));
    }

    @RequireRole(RoleCode.ADMIN)
    @RequireActiveUser
    @PatchMapping("/{userId}/status")
    public ApiResponse<UserSummaryDto> setStatus(@PathVariable String userId, @RequestBody @Valid StatusInput input) {
        return ApiResponse.ok(users.setStatus(AuthContext.requireCurrentUser(), userId, input.status()));
    }

    public record StatusInput(@NotNull UserStatus status) {}
}
