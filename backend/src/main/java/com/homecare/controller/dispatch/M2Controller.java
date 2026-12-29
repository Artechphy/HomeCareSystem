package com.homecare.controller.dispatch;

import com.homecare.common.api.ApiResponse;
import com.homecare.common.api.BusinessException;
import com.homecare.common.api.PageResult;
import com.homecare.auth.*;
import com.homecare.contract.M1PlatformFacade;
import com.homecare.contract.visit.VisitTypes.Window;
import com.homecare.domain.dispatch.M2Exception;
import com.homecare.domain.dispatch.ReservationRecord;
import com.homecare.service.dispatch.*;
import com.homecare.repository.dispatch.JdbcM2Store;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

/**
 * M2 HTTP 接口层（04-backend-design.md 清单）。
 *
 * <p>写操作校验资源归属：老人只能操作自己的预约、劳务只能退自己的单、管理员可监管。
 * 业务错误码由 M2Exception 映射到 400/404/409，统一走 core 的 ApiResponse 信封。</p>
 */
@RestController
@RequestMapping("/api/m2")
public class M2Controller {
    private final DispatchService dispatch;
    private final QuoteService quote;
    private final CandidateRanker ranker;
    private final TimeResourceService timeResource;
    private final OnceBillingService billing;
    private final M1PlatformFacade platform;
    private final JdbcM2Store store;

    public M2Controller(DispatchService dispatch, QuoteService quote, CandidateRanker ranker,
                        TimeResourceService timeResource, OnceBillingService billing,
                        M1PlatformFacade platform, JdbcM2Store store) {
        this.dispatch = dispatch;
        this.quote = quote;
        this.ranker = ranker;
        this.timeResource = timeResource;
        this.billing = billing;
        this.platform = platform;
        this.store = store;
    }

    private static String currentUserId() {
        return AuthContext.requireCurrentUser().userId();
    }

    // ---------- 可用时段 ----------

    @RequireRole({RoleCode.WORKER, RoleCode.ADMIN})
    @GetMapping("/availability")
    public ApiResponse<PageResult<AvailabilityDto>> availability(
            @RequestParam(required = false) String workerId,
            @RequestParam(required = false) LocalDate date,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        String viewer = currentUserId();
        RoleCode role = AuthContext.requireCurrentUser().role();
        // 劳务只能看自己的可用时段，管理员可看指定劳务
        String filter = role == RoleCode.WORKER ? viewer : workerId;
        var all = timeResource.listAvailability(filter, date);
        return ApiResponse.ok(paginate(all, page, pageSize, this::availabilityDto));
    }

    @RequireRole(RoleCode.WORKER)
    @RequireActiveUser
    @PostMapping("/availability")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<AvailabilityDto> publish(@RequestBody @Valid AvailabilityInput input) {
        String workerId = currentUserId();
        requireRole(workerId, RoleCode.WORKER);
        if (platform.listWorkerSkillIds(workerId).isEmpty()) {
            throw new M2Exception(12001);
        }
        store.prepareIds();
        String availabilityId = (input.availabilityId() == null || input.availabilityId().isBlank())
                ? com.homecare.domain.dispatch.Ids.assignment().replace("A-", "AV-")
                : input.availabilityId();
        var a = timeResource.publish(availabilityId, workerId, input.serviceDate(),
                input.startTime(), input.endTime());
        return ApiResponse.ok(availabilityDto(a));
    }

    @RequireRole(RoleCode.WORKER)
    @RequireActiveUser
    @DeleteMapping("/availability/{availabilityId}")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<AvailabilityDto> withdraw(@PathVariable String availabilityId) {
        String workerId = currentUserId();
        // 先锁对应可用时段行并核验归属
        var locked = store.lockAvailability(availabilityId);
        if (locked == null) throw new M2Exception(12002);
        if (!workerId.equals(locked.workerId)) throw new M2Exception(12003);
        // 覆盖中的有效任务存在则拒绝（T11）：任一 LOCKED 占用与该可用时段存在时间重叠即禁止撤回
        boolean occupied = timeResource.slots(workerId, locked.serviceDate).stream().anyMatch(s ->
                s.startTime().isBefore(locked.endTime) && locked.startTime.isBefore(s.endTime()));
        if (occupied) throw new M2Exception(12003);
        var a = timeResource.withdraw(availabilityId, av -> false);
        return ApiResponse.ok(availabilityDto(a));
    }

    // ---------- 日历 ----------

    @RequireAuth
    @GetMapping("/slots")
    public ApiResponse<PageResult<SlotDto>> slots(
            @RequestParam(required = false) String ownerId,
            @RequestParam(required = false) LocalDate date,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        String viewer = currentUserId();
        RoleCode role = AuthContext.requireCurrentUser().role();
        String filter = role == RoleCode.ADMIN ? ownerId : viewer;
        var all = timeResource.slots(filter, date);
        return ApiResponse.ok(paginate(all, page, pageSize, s ->
                new SlotDto(s.sourceType().name(), s.ownerId(), s.serviceDate(),
                        s.startTime(), s.endTime(), "LOCKED")));
    }

    // ---------- 预约 ----------

    @RequireRole(RoleCode.ELDER)
    @RequireActiveUser
    @PostMapping("/reservations/preview")
    public ApiResponse<QuoteDto> preview(@RequestBody @Valid DraftInput input) {
        Window window = window(input.serviceDate(), input.startTime(), input.endTime());
        QuoteService.Quote q = quote.quote(window, toMinutes(input.items()));
        // 试算可匹配人数（不锁资源、不建单）
        List<String> serviceIds = input.items().stream().map(ItemInput::serviceId).toList();
        var ranked = ranker.rank(currentUserId(), serviceIds, window, Set.of());
        return ApiResponse.ok(new QuoteDto(q.total(), q.lines().stream()
                        .map(l -> new QuotedItemDto(l.serviceId(), l.minutes(), l.hourlyRate())).toList(),
                ranked.size(), ranked.stream().map(CandidateRanker.Ranked::reason).toList()));
    }

    @RequireRole(RoleCode.ELDER)
    @RequireActiveUser
    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<ReservationDto> reserve(@RequestBody @Valid SubmitInput input) {
        String elderId = currentUserId();
        Window window = window(input.serviceDate(), input.startTime(), input.endTime());
        var result = dispatch.reserve(elderId, input.requestId(), window,
                toMinutesQuoted(input.items()), toRatesQuoted(input.items()), input.note());
        return ApiResponse.ok(reservationDto(result.reservation(), result.assignmentId(), result.orderId()));
    }

    @RequireRole({RoleCode.ELDER, RoleCode.ADMIN})
    @GetMapping("/reservations")
    public ApiResponse<PageResult<ReservationDto>> reservations(
            @RequestParam(required = false) String elderId,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        String viewer = currentUserId();
        RoleCode role = AuthContext.requireCurrentUser().role();
        if (role == RoleCode.ELDER && !viewer.equals(elderId) && elderId != null) throw new M2Exception(12003);
        String filter = role == RoleCode.ELDER ? viewer : elderId;
        var all = dispatch.listByElder(filter);
        return ApiResponse.ok(paginate(all, page, pageSize,
                r -> reservationDto(r, r.activeAssignmentId(), store.orderIdOfReservation(r.reservationId()))));
    }

    @RequireRole({RoleCode.ELDER, RoleCode.ADMIN})
    @GetMapping("/reservations/{reservationId}")
    public ApiResponse<ReservationDto> reservation(@PathVariable String reservationId) {
        ReservationRecord r = dispatch.find(reservationId);
        requireOwner(r.elderId());
        return ApiResponse.ok(reservationDto(r, r.activeAssignmentId(),
                store.orderIdOfReservation(r.reservationId())));
    }

    @RequireRole(RoleCode.ADMIN)
    @GetMapping("/reservations/{reservationId}/assignments")
    public ApiResponse<List<AssignmentDto>> assignments(@PathVariable String reservationId) {
        dispatch.find(reservationId);
        var rows = store.assignmentsOf(reservationId).stream()
                .map(a -> new AssignmentDto(a.assignmentId, a.workerId, reservationId,
                        a.score, a.reason, a.status, a.orderId, a.endReason)).toList();
        return ApiResponse.ok(rows);
    }

    @RequireRole(RoleCode.ELDER)
    @RequireActiveUser
    @PostMapping("/reservations/{reservationId}/retry")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<ReservationDto> retry(@PathVariable String reservationId) {
        var result = dispatch.retry(currentUserId(), reservationId);
        return ApiResponse.ok(reservationDto(result.reservation(), result.assignmentId(), result.orderId()));
    }

    @RequireRole(RoleCode.ELDER)
    @RequireActiveUser
    @PostMapping("/reservations/{reservationId}/cancel")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<ReservationDto> cancel(@PathVariable String reservationId,
                                              @RequestBody @Valid ReasonInput input) {
        try {
            var r = dispatch.cancel(currentUserId(), reservationId, input.reason());
            return ApiResponse.ok(reservationDto(r, r.activeAssignmentId(), null));
        } catch (BusinessException ex) {
            if (ex.code() == 13007) throw new M2Exception(12007);
            throw ex;
        }
    }

    @RequireRole(RoleCode.WORKER)
    @RequireActiveUser
    @PostMapping("/assignments/{assignmentId}/return")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<AssignmentDto> giveBack(@PathVariable String assignmentId,
                                               @RequestBody @Valid ReasonInput input) {
        String workerId = currentUserId();
        try {
            dispatch.giveBack(workerId, assignmentId, input.reason());
        } catch (BusinessException ex) {
            if (ex.code() == 13007) throw new M2Exception(12007);
            throw ex;
        }
        // 严格遵守隐私与 OpenAPI 契约：仅返回原 RETURNED 指派，不向退单劳务暴露新接单劳务
        var original = store.assignmentEntity(assignmentId);
        if (original == null) throw new M2Exception(12002);
        return ApiResponse.ok(new AssignmentDto(original.assignmentId, original.workerId,
                original.reservationId, original.score, original.reason, original.status,
                original.orderId, original.endReason));
    }

    // ---------- 结算 ----------

    @RequireRole(RoleCode.ADMIN)
    @GetMapping("/settlements")
    public ApiResponse<PageResult<SettlementDto>> settlements(
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        var pending = billing.listAll().stream()
                .filter(s -> "PENDING".equals(s.status()))
                .map(s -> new SettlementDto(s.settlementId(), s.orderId(), s.elderId(), s.workerId(),
                        s.periodLabel(), s.amount(), s.status(), s.reviewNote()))
                .toList();
        return ApiResponse.ok(paginate(pending, page, pageSize, x -> x));
    }

    @RequireRole(RoleCode.ADMIN)
    @RequireActiveUser
    @PostMapping("/settlements/{settlementId}/review")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<SettlementDto> review(@PathVariable String settlementId,
                                             @RequestBody @Valid ReviewInput input) {
        var s = billing.review(settlementId, input.amount(), currentUserId(), input.reason());
        return ApiResponse.ok(new SettlementDto(s.settlementId(), s.orderId(), s.elderId(), s.workerId(),
                s.periodLabel(), s.amount(), s.status(), s.reviewNote()));
    }

    // ---------- 辅助 ----------

    private void requireRole(String userId, RoleCode expected) {
        platform.requireUserWithRole(userId, expected);
    }

    private void requireOwner(String elderId) {
        String viewer = currentUserId();
        RoleCode role = AuthContext.requireCurrentUser().role();
        if (role == RoleCode.ELDER && !viewer.equals(elderId)) throw new M2Exception(12003);
    }

    private static Window window(LocalDate date, LocalTime start, LocalTime end) {
        try {
            return new Window(date, start, end);
        } catch (IllegalArgumentException e) {
            throw new M2Exception(12001);
        }
    }

    private static Map<String, Integer> toMinutes(List<ItemInput> items) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (ItemInput i : items) {
            if (m.put(i.serviceId(), i.minutes()) != null) throw new M2Exception(12001);
        }
        return m;
    }

    private static Map<String, Integer> toMinutesQuoted(List<QuotedItemInput> items) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (QuotedItemInput i : items) {
            if (m.put(i.serviceId(), i.minutes()) != null) throw new M2Exception(12001);
        }
        return m;
    }

    private static Map<String, BigDecimal> toRatesQuoted(List<QuotedItemInput> items) {
        Map<String, BigDecimal> m = new LinkedHashMap<>();
        for (QuotedItemInput i : items) {
            if (m.put(i.serviceId(), i.hourlyRate()) != null) throw new M2Exception(12001);
        }
        return m;
    }

    private static <T, R> PageResult<R> paginate(List<T> all, int page, int pageSize,
                                                 java.util.function.Function<T, R> map) {
        int from = Math.min((page - 1) * pageSize, all.size());
        int to = Math.min(from + pageSize, all.size());
        return new PageResult<>(all.subList(from, to).stream().map(map).toList(), all.size(), page, pageSize);
    }

    private AvailabilityDto availabilityDto(com.homecare.domain.dispatch.Availability a) {
        return new AvailabilityDto(a.availabilityId(), a.workerId(), a.serviceDate(), a.startTime(), a.endTime());
    }

    private ReservationDto reservationDto(ReservationRecord r, String assignmentId, String orderId) {
        List<QuotedItemDto> items = r.minutes().entrySet().stream()
                .map(e -> new QuotedItemDto(e.getKey(), e.getValue(), r.rates().get(e.getKey())))
                .sorted(Comparator.comparing(QuotedItemDto::serviceId)).toList();
        return new ReservationDto(r.reservationId(), r.elderId(), r.status(), items, r.workerId(),
                orderId, r.note(), r.window().serviceDate(), r.window().startTime(), r.window().endTime());
    }

    // ---------- DTO ----------

    public record WindowInput(@NotNull LocalDate serviceDate, @NotNull LocalTime startTime, @NotNull LocalTime endTime) {}
    public record ItemInput(@NotBlank String serviceId, @Min(1) @Max(1439) int minutes) {}
    public record QuotedItemInput(@NotBlank String serviceId, @Min(1) @Max(1439) int minutes,
                                  @NotNull BigDecimal hourlyRate) {}
    public record DraftInput(@NotNull LocalDate serviceDate, @NotNull LocalTime startTime, @NotNull LocalTime endTime,
                             @NotEmpty List<@Valid ItemInput> items, String note) {}
    public record SubmitInput(@NotNull LocalDate serviceDate, @NotNull LocalTime startTime, @NotNull LocalTime endTime,
                              @NotEmpty List<@Valid QuotedItemInput> items, String note,
                              @NotBlank @Size(max = 32) String requestId) {}
    public record AvailabilityInput(@Size(max = 32) String availabilityId, @NotNull LocalDate serviceDate,
                                    @NotNull LocalTime startTime, @NotNull LocalTime endTime) {}
    public record ReasonInput(@NotBlank String reason) {}
    public record ReviewInput(@NotNull @DecimalMin("0") BigDecimal amount, @NotBlank String reason) {}

    public record AvailabilityDto(String availabilityId, String workerId, LocalDate serviceDate,
                                  LocalTime startTime, LocalTime endTime) {}
    public record SlotDto(String sourceType, String ownerId, LocalDate serviceDate, LocalTime startTime,
                          LocalTime endTime, String status) {}
    public record QuotedItemDto(String serviceId, int minutes, BigDecimal hourlyRate) {}
    public record QuoteDto(BigDecimal amount, List<QuotedItemDto> items, int eligibleCount, List<String> reasons) {}
    public record ReservationDto(String reservationId, String elderId, String status, List<QuotedItemDto> items,
                                 String workerId, String orderId, String note, LocalDate serviceDate,
                                 LocalTime startTime, LocalTime endTime) {}
    public record AssignmentDto(String assignmentId, String workerId, String reservationId, BigDecimal score,
                                String reason, String status, String orderId, String endReason) {}
    public record SettlementDto(String settlementId, String orderId, String elderId, String workerId,
                                String periodLabel, BigDecimal amount, String status, String reviewNote) {}
}
