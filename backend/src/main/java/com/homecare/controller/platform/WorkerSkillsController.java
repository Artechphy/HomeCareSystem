package com.homecare.controller.platform;

import com.homecare.common.api.ApiResponse;
import com.homecare.auth.AuthContext;
import com.homecare.auth.RequireActiveUser;
import com.homecare.auth.RequireAuth;
import com.homecare.auth.RequireRole;
import com.homecare.auth.RoleCode;
import com.homecare.service.platform.WorkerSkillsService;
import com.homecare.service.platform.WorkerSkillsService.SkillsView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/m1/workers/{workerId}/skills")
public class WorkerSkillsController {
    private final WorkerSkillsService skills;

    public WorkerSkillsController(WorkerSkillsService skills) {
        this.skills = skills;
    }

    @RequireAuth
    @GetMapping
    public ApiResponse<SkillsView> read(@PathVariable String workerId) {
        return ApiResponse.ok(skills.read(AuthContext.requireCurrentUser(), workerId));
    }

    @RequireRole({RoleCode.WORKER, RoleCode.ADMIN})
    @RequireActiveUser
    @PutMapping
    public ApiResponse<SkillsView> replace(@PathVariable String workerId, @RequestBody @Valid SkillInput input) {
        return ApiResponse.ok(skills.replace(AuthContext.requireCurrentUser(), workerId, input.serviceIds()));
    }

    public record SkillInput(@NotNull List<String> serviceIds) {}
}
