package com.homecare.controller.fulfillment;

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
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.State;
import com.homecare.domain.fulfillment.CaseKind;
import com.homecare.domain.fulfillment.ReviewDecision;
import com.homecare.entity.fulfillment.M3ExceptionEntity;
import com.homecare.entity.fulfillment.M3WorkOrderEntity;
import com.homecare.service.fulfillment.ExceptionService;
import com.homecare.service.fulfillment.FulfillmentQueryService;
import com.homecare.service.fulfillment.FulfillmentService;
import com.homecare.service.fulfillment.OrderViewAssembler;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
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
 * M3 履约模块 HTTP 入口（/api/m3），接口形式与 contracts/shared/development-kit/openapi/home-care.json 一致。
 * 角色：ELDER、WORKER、ADMIN；权限码沿用 M3_WORKORDER_CHECKIN / M3_WORKORDER_CONFIRM / M3_EXCEPTION_RESOLVE。
 */
@RestController
@RequestMapping("/api/m3")
public class M3Controller {
    private final FulfillmentService fulfillment;
    private final ExceptionService exceptionService;
    private final FulfillmentQueryService queries;
    private final OrderViewAssembler views;

    public M3Controller(FulfillmentService fulfillment, ExceptionService exceptionService,
                        FulfillmentQueryService queries, OrderViewAssembler views) {
        this.fulfillment = fulfillment;
        this.exceptionService = exceptionService;
        this.queries = queries;
        this.views = views;
    }

    @RequireAuth
    @GetMapping("/orders")
    public ApiResponse<PageResult<VisitView>> listOrders(
            @RequestParam(required = false) State status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate serviceDate,
            @RequestParam(required = false) Source sourceType,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        UserPrincipal current = AuthContext.requireCurrentUser();
        return ApiResponse.ok(queries.listOrders(current, status, serviceDate, sourceType, page, pageSize));
    }

    @RequireAuth
    @GetMapping("/orders/{orderId}")
    public ApiResponse<VisitView> order(@PathVariable String orderId) {
        return ApiResponse.ok(queries.visitView(AuthContext.requireCurrentUser(), orderId));
    }

    @RequireAuth
    @GetMapping("/orders/{orderId}/record")
    public ApiResponse<RecordView> record(@PathVariable String orderId) {
        return ApiResponse.ok(queries.recordView(AuthContext.requireCurrentUser(), orderId));
    }

    @RequireAuth
    @GetMapping("/orders/{orderId}/events")
    public ApiResponse<List<AuditView>> events(@PathVariable String orderId) {
        return ApiResponse.ok(queries.events(AuthContext.requireCurrentUser(), orderId));
    }

    @RequireRole(RoleCode.ELDER)
    @RequireActiveUser
    @RequirePermission(PermissionCode.M3_WORKORDER_CONFIRM)
    @PostMapping("/orders/{orderId}/code")
    public ApiResponse<PassView> issueCode(@PathVariable String orderId) {
        return ApiResponse.ok(fulfillment.issueCode(AuthContext.requireCurrentUser(), orderId));
    }

    @RequireRole(RoleCode.WORKER)
    @RequireActiveUser
    @RequirePermission(PermissionCode.M3_WORKORDER_CHECKIN)
    @PostMapping("/orders/{orderId}/check-in")
    public ApiResponse<VisitView> checkIn(@PathVariable String orderId, @RequestBody @Valid CheckInRequest request) {
        M3WorkOrderEntity order = fulfillment.checkIn(AuthContext.requireCurrentUser(), orderId, request.code());
        return ApiResponse.ok(queries.visitViewFor(order));
    }

    @RequireRole(RoleCode.WORKER)
    @RequireActiveUser
    @RequirePermission(PermissionCode.M3_WORKORDER_CHECKIN)
    @PostMapping("/orders/{orderId}/check-out")
    public ApiResponse<VisitView> checkOut(@PathVariable String orderId, @RequestBody @Valid CheckoutRequest request) {
        M3WorkOrderEntity order = fulfillment.checkOut(AuthContext.requireCurrentUser(), orderId, request.summary());
        return ApiResponse.ok(queries.visitViewFor(order));
    }

    @RequireRole(RoleCode.ELDER)
    @RequireActiveUser
    @RequirePermission(PermissionCode.M3_WORKORDER_CONFIRM)
    @PostMapping("/orders/{orderId}/confirm")
    public ApiResponse<VisitView> confirm(@PathVariable String orderId) {
        M3WorkOrderEntity order = fulfillment.complete(AuthContext.requireCurrentUser(), orderId);
        return ApiResponse.ok(queries.visitViewFor(order));
    }

    @RequireRole(RoleCode.ELDER)
    @RequireActiveUser
    @RequirePermission(PermissionCode.M3_WORKORDER_CONFIRM)
    @PostMapping("/orders/{orderId}/rating")
    public ApiResponse<RecordView> rate(@PathVariable String orderId, @RequestBody @Valid RatingRequest request) {
        fulfillment.rate(AuthContext.requireCurrentUser(), orderId, request.rating(), request.comment());
        return ApiResponse.ok(queries.recordViewFor(queries.requireByOrderId(orderId)));
    }

    @RequireRole({RoleCode.ELDER, RoleCode.WORKER, RoleCode.ADMIN})
    @RequireActiveUser
    @PostMapping("/orders/{orderId}/exceptions")
    public ApiResponse<CaseView> report(@PathVariable String orderId, @RequestBody @Valid IssueRequest request) {
        M3ExceptionEntity entity = exceptionService.report(AuthContext.requireCurrentUser(), orderId,
                request.kind(), request.reason());
        return ApiResponse.ok(views.toCaseView(entity));
    }

    @RequireAuth
    @GetMapping("/exceptions")
    public ApiResponse<PageResult<CaseView>> listExceptions(
            @RequestParam(required = false) String orderId,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        PageResult<M3ExceptionEntity> result = exceptionService.list(AuthContext.requireCurrentUser(),
                orderId == null || orderId.isBlank() ? null : orderId, page, pageSize);
        List<CaseView> items = result.items().stream().map(views::toCaseView).toList();
        return ApiResponse.ok(new PageResult<>(items, result.total(), result.page(), result.pageSize()));
    }

    @RequireRole(RoleCode.ADMIN)
    @RequireActiveUser
    @RequirePermission(PermissionCode.M3_EXCEPTION_RESOLVE)
    @PostMapping("/exceptions/{caseId}/resolve")
    public ApiResponse<CaseView> resolve(@PathVariable String caseId, @RequestBody @Valid ResolveRequest request) {
        M3ExceptionEntity entity = exceptionService.resolve(AuthContext.requireCurrentUser(), caseId,
                request.decision(), request.note());
        return ApiResponse.ok(views.toCaseView(entity));
    }

    public record CheckInRequest(@NotBlank @Pattern(regexp = "[0-9]{6}", message = "服务码须为 6 位数字") String code) {}

    public record CheckoutRequest(@NotBlank @Size(max = 2000) String summary) {}

    public record RatingRequest(@NotNull @Min(1) @Max(5) Integer rating, @Size(max = 500) String comment) {}

    public record IssueRequest(@NotNull CaseKind kind, @NotBlank @Size(max = 1000) String reason) {}

    public record ResolveRequest(@NotNull ReviewDecision decision, @NotBlank @Size(max = 1000) String note) {}
}