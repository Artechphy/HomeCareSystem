package com.homecare.controller.agreement;

import com.homecare.common.api.ApiResponse;
import com.homecare.common.api.PageResult;
import com.homecare.auth.AuthContext;
import com.homecare.auth.PermissionCode;
import com.homecare.auth.RequireActiveUser;
import com.homecare.auth.RequireAuth;
import com.homecare.auth.RequirePermission;
import com.homecare.auth.RequireRole;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.service.agreement.AgreementService;
import com.homecare.service.agreement.ChangeService;
import com.homecare.service.agreement.PayrollService;
import com.homecare.service.agreement.ActivationService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * M4 长期合同与周期薪资 HTTP 入口（/api/m4），与 contracts/shared/development-kit/openapi/home-care.json 一致。
 * 老/劳：签约、预览、变更、表决；全部已登录角色可查（仍校验资源归属）；管理员：月末核算与复核。
 */
@RestController
@RequestMapping("/api/m4")
@Validated
public class M4Controller {

    private final AgreementService agreements;
    private final ChangeService changeService;
    private final ActivationService activation;
    private final PayrollService payroll;

    public M4Controller(AgreementService agreements, ChangeService changeService,
                        ActivationService activation, PayrollService payroll) {
        this.agreements = agreements;
        this.changeService = changeService;
        this.activation = activation;
        this.payroll = payroll;
    }

    @PostMapping("/contracts/preview")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER})
    @RequireActiveUser
    @RequirePermission(PermissionCode.M4_CONTRACT_CONFIRM)
    public ApiResponse<M4Views.ScheduleView> preview(@RequestBody M4Requests.ProposalInput body) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(agreements.preview(principal, body));
    }

    @PostMapping("/contracts")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER})
    @RequireActiveUser
    @RequirePermission(PermissionCode.M4_CONTRACT_CONFIRM)
    public ApiResponse<M4Views.ContractView> propose(@RequestBody M4Requests.ProposalInput body) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(agreements.propose(principal, body));
    }

    @GetMapping("/contracts")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER, RoleCode.ADMIN})
    public ApiResponse<PageResult<M4Views.ContractView>> contracts(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(agreements.listContracts(principal, status, page, pageSize));
    }

    @GetMapping("/contracts/{contractId}")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER, RoleCode.ADMIN})
    public ApiResponse<M4Views.ContractView> contract(@PathVariable String contractId) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(agreements.getContract(principal, contractId));
    }

    @GetMapping("/contracts/{contractId}/occurrences")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER, RoleCode.ADMIN})
    public ApiResponse<PageResult<M4Views.OccurrenceView>> occurrences(
            @PathVariable String contractId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate serviceDate,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(agreements.listOccurrences(principal, contractId, serviceDate, page, pageSize));
    }

    @GetMapping("/contracts/{contractId}/changes")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER, RoleCode.ADMIN})
    public ApiResponse<List<M4Views.ChangeView>> changes(@PathVariable String contractId) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(agreements.listChanges(principal, contractId));
    }

    @PostMapping("/contracts/{contractId}/changes")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER})
    @RequireActiveUser
    @RequirePermission(PermissionCode.M4_CONTRACT_CONFIRM)
    public ApiResponse<M4Views.ChangeView> proposeChange(@PathVariable String contractId,
                                                         @RequestBody M4Requests.AmendInput body) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(changeService.proposeChange(principal, contractId, body));
    }

    @GetMapping("/changes/{changeId}/preview")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER})
    @RequirePermission(PermissionCode.M4_CONTRACT_CONFIRM)
    public ApiResponse<M4Views.ScheduleView> changePreview(@PathVariable String changeId) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(changeService.previewChange(principal, changeId));
    }

    @PostMapping("/changes/{changeId}/decision")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER})
    @RequireActiveUser
    @RequirePermission(PermissionCode.M4_CONTRACT_CONFIRM)
    public ApiResponse<M4Views.ContractView> decide(@PathVariable String changeId,
                                                    @RequestBody M4Requests.DecisionInput body) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(activation.decide(principal, changeId, body == null ? null : body.approved()));
    }

    @GetMapping("/settlements")
    @RequireAuth
    @RequireRole({RoleCode.ELDER, RoleCode.WORKER, RoleCode.ADMIN})
    public ApiResponse<PageResult<M4Views.PayrollView>> settlements(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String contractId,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(payroll.listPayroll(principal, status, contractId, page, pageSize));
    }

    @PostMapping("/contracts/{contractId}/close-month")
    @RequireAuth
    @RequireRole({RoleCode.ADMIN})
    @RequireActiveUser
    public ApiResponse<M4Views.PayrollView> closeMonth(@PathVariable String contractId,
                                                       @RequestBody M4Requests.CloseMonthInput body) {
        return ApiResponse.ok(payroll.closeMonth(contractId, body == null ? null : body.periodStart()));
    }

    @PostMapping("/settlements/{settlementId}/review")
    @RequireAuth
    @RequireRole({RoleCode.ADMIN})
    @RequireActiveUser
    public ApiResponse<M4Views.PayrollView> review(@PathVariable String settlementId,
                                                   @RequestBody M4Requests.ReviewInput body) {
        UserPrincipal principal = AuthContext.requireCurrentUser();
        return ApiResponse.ok(payroll.review(principal, settlementId,
                body == null ? null : body.amount(), body == null ? null : body.reason()));
    }
}
