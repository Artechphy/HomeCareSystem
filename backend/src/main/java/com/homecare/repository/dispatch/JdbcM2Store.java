package com.homecare.repository.dispatch;

import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.contract.visit.VisitTypes.Window;
import com.homecare.domain.dispatch.Availability;
import com.homecare.domain.dispatch.Ids;
import com.homecare.domain.dispatch.M2ConflictException;
import com.homecare.domain.dispatch.M2Exception;
import com.homecare.domain.dispatch.ReservationRecord;
import com.homecare.domain.dispatch.SlotRecord;
import com.homecare.entity.dispatch.*;
import com.homecare.mapper.dispatch.*;
import com.homecare.service.dispatch.OnceBillingService.OnceSettlement;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Supplier;

/**
 * M2 的 PostgreSQL 仓储实现：把领域服务的读写请求映射到 6 张 m2_* 表。
 *
 * <p>领域判定（ADR-003 时间窗口、ADR-005 派单、ADR-002 按次结算）仍在纯 Java
 * 领域内核里完成；本类只负责把仓储接口的数据来源切换到数据库，并由 PG16 的
 * gist EXCLUDE / CHECK / 唯一索引做最终一致性兜底。</p>
 */
@Component
public class JdbcM2Store implements TimeResourceStore, DispatchStore, BillingStore {

    private static final ZoneOffset SHANGHAI = ZoneOffset.ofHours(8);

    private final AvailabilityMapper availabilityMapper;
    private final ReservationMapper reservationMapper;
    private final ReservationServiceMapper reservationServiceMapper;
    private final AssignmentMapper assignmentMapper;
    private final TimeWindowSlotMapper slotMapper;
    private final OnceSettlementMapper settlementMapper;
    private final TransactionTemplate savepointTx;

    public JdbcM2Store(AvailabilityMapper availabilityMapper, ReservationMapper reservationMapper,
                       ReservationServiceMapper reservationServiceMapper, AssignmentMapper assignmentMapper,
                       TimeWindowSlotMapper slotMapper, OnceSettlementMapper settlementMapper,
                       PlatformTransactionManager txManager) {
        this.availabilityMapper = availabilityMapper;
        this.reservationMapper = reservationMapper;
        this.reservationServiceMapper = reservationServiceMapper;
        this.assignmentMapper = assignmentMapper;
        this.slotMapper = slotMapper;
        this.settlementMapper = settlementMapper;
        this.savepointTx = new TransactionTemplate(txManager);
        this.savepointTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
    }

    @Override
    public <T> T runInSavepoint(Supplier<T> action) {
        return savepointTx.execute(status -> action.get());
    }

    private static boolean hasSqlState(Throwable ex, String state) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SQLException sqlEx && state.equals(sqlEx.getSQLState())) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    @Override
    public synchronized void prepareIds() {
        // 首次业务操作时读取当前库，避免启动时强依赖数据库。
        Long max = assignmentMapper.selectMaxIdSequence();
        Ids.seedAbove(max == null ? 0 : max);
    }

    // ==================== TimeResourceStore ====================

    @Override
    public Collection<Availability> availabilities() {
        return availabilityMapper.selectList(null).stream().map(e ->
                new Availability(e.availabilityId, e.workerId, e.serviceDate, e.startTime, e.endTime)).toList();
    }

    @Override
    public Collection<SlotRecord> lockedSlots() {
        return slotMapper.selectAllLocked().stream().map(JdbcM2Store::toSlot).toList();
    }

    @Override
    public Set<String> releasedKeys() {
        return new HashSet<>(slotMapper.selectReleasedKeys());
    }

    @Override
    public void saveAvailability(Availability a) {
        if (availabilityMapper.countOverlap(a.workerId(), a.serviceDate(), a.startTime(), a.endTime()) > 0) {
            throw new M2Exception(12003);
        }
        AvailabilityEntity e = new AvailabilityEntity();
        e.availabilityId = a.availabilityId();
        e.workerId = a.workerId();
        e.serviceDate = a.serviceDate();
        e.startTime = a.startTime();
        e.endTime = a.endTime();
        try {
            availabilityMapper.insert(e);
        } catch (DataIntegrityViolationException ex) {
            if (hasSqlState(ex, "23P01") || hasSqlState(ex, "23505")) {
                throw new M2ConflictException(List.of(a.serviceDate()), "WORKER");
            }
            throw ex;
        }
    }

    public AvailabilityEntity lockAvailability(String availabilityId) {
        return availabilityMapper.lockById(availabilityId);
    }

    @Override
    public void removeAvailability(String availabilityId) {
        availabilityMapper.deleteById(availabilityId);
    }

    @Override
    public void saveSlots(List<SlotRecord> slots) {
        for (SlotRecord s : slots) {
            String sourceType = s.sourceType().name();
            Optional<TimeWindowSlotEntity> existing = slotMapper.selectByVisit(sourceType, s.visitId()).stream()
                    .filter(x -> s.ownerRole().equals(x.ownerRole) && "LOCKED".equals(x.status))
                    .findFirst();
            if (existing.isPresent()) {
                if (toSlot(existing.get()).equals(s)) continue; // 幂等重放
                throw new M2Exception(12003);
            }
            TimeWindowSlotEntity e = new TimeWindowSlotEntity();
            e.slotId = s.ownerRole().charAt(0) + s.visitId();
            e.ownerId = s.ownerId();
            e.ownerRole = s.ownerRole();
            e.sourceType = sourceType;
            e.sourceId = s.sourceId();
            e.visitId = s.visitId();
            e.status = "LOCKED";
            e.serviceDate = s.serviceDate();
            e.startTime = s.startTime();
            e.endTime = s.endTime();
            try {
                slotMapper.insert(e);
            } catch (DataIntegrityViolationException ex) {
                if (hasSqlState(ex, "23P01") || hasSqlState(ex, "23505")) {
                    throw new M2ConflictException(List.of(s.serviceDate()), s.ownerRole());
                }
                throw ex;
            }
        }
    }

    @Override
    public void release(Source sourceType, String visitId, String idempotencyKey) {
        slotMapper.releaseByVisit(sourceType.name(), visitId);
        // releasedKeys() 由 RELEASED 行动态推导，无需额外表
    }

    private static SlotRecord toSlot(TimeWindowSlotEntity e) {
        return new SlotRecord(Source.valueOf(e.sourceType), e.sourceId, e.visitId,
                e.ownerId, e.ownerRole, e.serviceDate, e.startTime, e.endTime);
    }

    // ==================== DispatchStore ====================

    @Override
    public Optional<ReservationRecord> findByRequest(String elderId, String requestId) {
        ReservationEntity e = reservationMapper.selectByRequest(elderId, requestId);
        return e == null ? Optional.empty() : Optional.of(toRecordInstance(e));
    }

    @Override
    public Optional<ReservationRecord> find(String reservationId) {
        ReservationEntity e = reservationMapper.selectById(reservationId);
        return e == null ? Optional.empty() : Optional.of(toRecordInstance(e));
    }

    @Override
    public Optional<ReservationRecord> lockReservation(String reservationId) {
        ReservationEntity e = reservationMapper.lockById(reservationId);
        return e == null ? Optional.empty() : Optional.of(toRecordInstance(e));
    }

    @Override
    public void lockAssignment(String assignmentId) {
        assignmentMapper.lockById(assignmentId);
    }

    public AssignmentEntity assignmentEntity(String assignmentId) {
        return assignmentMapper.selectById(assignmentId);
    }

    @Override
    public List<ReservationRecord> listByElder(String elderId) {
        List<ReservationEntity> rows = elderId == null
                ? reservationMapper.selectList(null)
                : reservationMapper.selectByElder(elderId);
        return rows.stream().map(this::toRecordInstance).toList();
    }

    @Override
    public List<ReservationRecord> reservations() {
        return reservationMapper.selectList(null).stream().map(this::toRecordInstance).toList();
    }

    @Override
    public void save(ReservationRecord r) {
        ReservationEntity existing = reservationMapper.selectById(r.reservationId());
        if (existing == null) {
            ReservationEntity e = new ReservationEntity();
            e.reservationId = r.reservationId();
            e.elderId = r.elderId();
            e.requestId = r.requestId();
            e.status = r.status();
            e.note = r.note();
            e.createdAt = OffsetDateTime.ofInstant(r.createdAt(), SHANGHAI);
            e.serviceDate = r.window().serviceDate();
            e.startTime = r.window().startTime();
            e.endTime = r.window().endTime();
            try {
                reservationMapper.insert(e);
            } catch (DataIntegrityViolationException ex) {
                if (hasSqlState(ex, "23505")) {
                    throw new M2Exception(12006);
                }
                throw ex;
            }
            for (Map.Entry<String, Integer> item : r.minutes().entrySet()) {
                ReservationServiceEntity s = new ReservationServiceEntity();
                s.reservationId = r.reservationId();
                s.serviceId = item.getKey();
                s.minutes = item.getValue();
                s.hourlyRate = r.rates().get(item.getKey());
                reservationServiceMapper.insertSnapshot(s);
            }
        } else {
            ReservationEntity patch = new ReservationEntity();
            patch.reservationId = r.reservationId();
            patch.status = r.status();
            reservationMapper.updateById(patch);
        }
    }

    public Optional<Visit> assignment(String assignmentId) {
        AssignmentEntity assignment = assignmentMapper.selectById(assignmentId);
        if (assignment == null) return Optional.empty();
        return find(assignment.reservationId)
                .map(reservation -> reservation.visit(assignment.assignmentId, assignment.workerId));
    }

    @Override
    public void saveAssignment(Visit visit) {
        saveAssignment(visit, BigDecimal.ZERO, "ADR-005 确定性派单：技能交集 / 可用时段 / 时间窗口硬过滤后择优");
    }

    @Override
    public void saveAssignment(Visit visit, BigDecimal score, String reason) {
        AssignmentEntity a = new AssignmentEntity();
        a.assignmentId = visit.key().visitId();
        a.reservationId = visit.sourceId();
        a.workerId = visit.workerId();
        a.score = score == null ? BigDecimal.ZERO : score;
        a.reason = (reason == null || reason.isBlank())
                ? "ADR-005 确定性派单：技能交集 / 可用时段 / 时间窗口硬过滤后择优"
                : reason;
        a.status = "ACTIVE";
        a.orderId = null;
        a.createdAt = OffsetDateTime.now(SHANGHAI);
        assignmentMapper.insert(a);
    }

    @Override
    public void setActiveOrder(String assignmentId, String orderId) {
        assignmentMapper.updateOrderId(assignmentId, orderId);
    }

    @Override
    public String activeOrderId(String assignmentId) {
        AssignmentEntity a = assignmentMapper.selectById(assignmentId);
        return a == null || !("ACTIVE".equals(a.status) || "FINISHED".equals(a.status)) ? null : a.orderId;
    }

    @Override
    public void removeActiveOrder(String assignmentId, String status) {
        removeActiveOrder(assignmentId, status, "工单结束");
    }

    @Override
    public void removeActiveOrder(String assignmentId, String status, String reason) {
        String storedReason = (reason == null || reason.isBlank()) ? "工单结束" : reason.trim();
        assignmentMapper.endAssignment(assignmentId, status, storedReason);
    }

    @Override
    public void markFinished(String reservationId, String assignmentId) {
        assignmentMapper.endAssignment(assignmentId, "FINISHED", "按次结算完成");
        ReservationEntity patch = new ReservationEntity();
        patch.reservationId = reservationId;
        patch.status = "FINISHED";
        reservationMapper.updateById(patch);
    }

    /** 由 m2_reservation + m2_reservation_service + m2_assignment 还原预约聚合。 */
    private ReservationRecord toRecordInstance(ReservationEntity e) {
        Map<String, Integer> minutes = new LinkedHashMap<>();
        Map<String, BigDecimal> rates = new LinkedHashMap<>();
        for (ReservationServiceEntity s : reservationServiceMapper.selectByReservation(e.reservationId)) {
            minutes.put(s.serviceId, s.minutes);
            rates.put(s.serviceId, s.hourlyRate);
        }
        Window w = new Window(e.serviceDate, e.startTime, e.endTime);
        ReservationRecord r = new ReservationRecord(e.reservationId, e.elderId, e.requestId,
                w, minutes, rates, e.note);
        AssignmentEntity current = assignmentMapper.selectCurrent(e.reservationId);
        if (current != null) r.setActive(current.assignmentId, current.workerId);
        r.status(e.status); // setActive 会把 status 置 MATCHED，此处恢复数据库真实状态
        for (AssignmentEntity a : assignmentMapper.selectByReservation(e.reservationId)) {
            if ("RETURNED".equals(a.status)) r.markReturned(a.workerId);
        }
        return r;
    }

    // ==================== 只读视图（供 Controller / 定时任务） ====================

    /** 某预约的全部指派留痕（按创建时间）。 */
    public List<AssignmentEntity> assignmentsOf(String reservationId) {
        return assignmentMapper.selectByReservation(reservationId);
    }

    /** 待结算扫描候选。 */
    public List<AssignmentEntity> settlementCandidates() {
        return assignmentMapper.selectSettlementCandidates();
    }

    /** 预约当前指派对应的 M3 工单号。 */
    public String orderIdOfReservation(String reservationId) {
        AssignmentEntity a = assignmentMapper.selectCurrent(reservationId);
        return a == null || !("ACTIVE".equals(a.status) || "FINISHED".equals(a.status)) ? null : a.orderId;
    }

    /** 已使用的最大工单序号（避免重启后 MO-N 与历史行冲突）。 */
    public long maxOrderSequence() {
        Long v = assignmentMapper.selectMaxOrderSequence();
        return v == null ? 0 : v;
    }

    // ==================== BillingStore ====================

    @Override
    public Optional<OnceSettlement> byAssignment(String assignmentId) {
        return Optional.ofNullable(settlementMapper.selectByAssignment(assignmentId)).map(JdbcM2Store::toSettlement);
    }

    @Override
    public Optional<OnceSettlement> byOrder(String orderId) {
        return Optional.ofNullable(settlementMapper.selectByOrder(orderId)).map(JdbcM2Store::toSettlement);
    }

    @Override
    public Optional<OnceSettlement> bySettlementId(String settlementId) {
        return Optional.ofNullable(settlementMapper.selectById(settlementId)).map(JdbcM2Store::toSettlement);
    }

    @Override
    public List<OnceSettlement> settlements() {
        return settlementMapper.selectList(null).stream().map(JdbcM2Store::toSettlement).toList();
    }

    @Override
    public void save(OnceSettlement s) {
        OnceSettlementEntity existing = settlementMapper.selectById(s.settlementId());
        if (existing == null) {
            OnceSettlementEntity e = new OnceSettlementEntity();
            e.settlementId = s.settlementId();
            e.orderId = s.orderId();
            e.assignmentId = s.assignmentId();
            e.elderId = s.elderId();
            e.workerId = s.workerId();
            e.periodLabel = s.periodLabel();
            e.amount = s.amount();
            e.status = s.status();
            e.createdAt = OffsetDateTime.now(SHANGHAI);
            e.quotedAmount = s.quotedAmount();
            settlementMapper.insert(e);
        } else {
            OnceSettlementEntity patch = new OnceSettlementEntity();
            patch.settlementId = s.settlementId();
            patch.amount = s.amount();
            patch.status = s.status();
            patch.reviewerId = s.reviewerId();
            patch.reviewNote = s.reviewNote();
            patch.reviewedAt = s.reviewedAt();
            settlementMapper.updateById(patch);
        }
    }

    private static OnceSettlement toSettlement(OnceSettlementEntity e) {
        return OnceSettlement.restore(e.settlementId, e.orderId, e.assignmentId, e.elderId,
                e.workerId, e.periodLabel, e.quotedAmount, e.amount, e.status,
                e.reviewerId, e.reviewNote, e.reviewedAt);
    }
}
