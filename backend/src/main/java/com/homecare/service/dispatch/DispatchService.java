package com.homecare.service.dispatch;

import com.homecare.auth.RoleCode;
import com.homecare.contract.M1PlatformFacade;
import com.homecare.contract.visit.WorkOrderFacade;
import com.homecare.contract.visit.VisitTypes.*;
import com.homecare.domain.dispatch.*;
import com.homecare.repository.dispatch.DispatchStore;
import com.homecare.repository.dispatch.InMemoryDispatchStore;
import java.math.BigDecimal;
import java.util.*;

/**
 * M2-03 派单编排：预约提交（幂等）、原子建单、竞争换候选、退单重派、取消。
 *
 * <p>流程：写预约与服务快照 → 候选排序 → 按排名逐个尝试：保存点锁双方时间资源 +
 * 建 M3 工单 + 回填 order_id，任一占用冲突换下一候选；老人自身冲突整笔失败；
 * 候选耗尽置 NO_CANDIDATE（不自动平移窗口）。</p>
 *
 * <p>聚合读写通过 {@link DispatchStore}：默认内存版供 T01~T11 回归，
 * Spring 装配注入 PostgreSQL 版；编排与判定逻辑不变。</p>
 */
public class DispatchService {

    private final M1PlatformFacade platform;
    private final CandidateRanker ranker;
    private final QuoteService quoteService;
    private final TimeResourceService timeResource;
    private final WorkOrderFacade workOrder;
    /** 指派持久化出口：真实实现写 m2_assignment 行；替身实现调用 MemoryKit.seedSource 供 M3 回查。 */
    private final java.util.function.Consumer<Visit> assignmentSink;
    /** 锁释放出口：真实实现更新 m2_time_window_slot；替身实现调用 MemoryKit.release。 */
    private final java.util.function.Consumer<Key> releaseSink;
    private final DispatchStore store;

    /** 领域回归用：内存仓储。 */
    public DispatchService(M1PlatformFacade platform, CandidateRanker ranker, QuoteService quoteService,
                           TimeResourceService timeResource, WorkOrderFacade workOrder,
                           java.util.function.Consumer<Visit> assignmentSink,
                           java.util.function.Consumer<Key> releaseSink) {
        this(platform, ranker, quoteService, timeResource, workOrder, assignmentSink, releaseSink,
                new InMemoryDispatchStore());
    }

    public DispatchService(M1PlatformFacade platform, CandidateRanker ranker, QuoteService quoteService,
                           TimeResourceService timeResource, WorkOrderFacade workOrder,
                           java.util.function.Consumer<Visit> assignmentSink,
                           java.util.function.Consumer<Key> releaseSink, DispatchStore store) {
        this.platform = platform;
        this.ranker = ranker;
        this.quoteService = quoteService;
        this.timeResource = timeResource;
        this.workOrder = workOrder;
        this.assignmentSink = assignmentSink;
        this.releaseSink = releaseSink;
        this.store = store;
    }

    private void releaseBoth(Key key) {
        timeResource.release(key);
        releaseSink.accept(key);
    }

    public record SubmitResult(ReservationRecord reservation, String assignmentId, String orderId, String workerId) {}

    /**
     * 提交预约并自动派单。requestId 按老人唯一且幂等：
     * 相同 requestId 且报价、时间、服务、备注完全一致返回原结果；载荷变化 12006。
     */
    public SubmitResult reserve(String elderId, String requestId, Window window,
                                Map<String, Integer> minutes, String note) {
        platform.requireUserWithRole(elderId, RoleCode.ELDER);
        QuoteService.Quote quote = quoteService.quote(window, minutes);

        Optional<ReservationRecord> previous = store.findByRequest(elderId, requestId);
        if (previous.isPresent()) {
            ReservationRecord old = previous.get();
            if (old.window().equals(window) && samePayload(old, quote, note)) {
                return toResult(old);
            }
            throw new M2Exception(12006);
        }

        Map<String, BigDecimal> rates = new LinkedHashMap<>();
        for (QuoteService.ServiceLine l : quote.lines()) rates.put(l.serviceId(), l.hourlyRate());
        store.prepareIds();
        ReservationRecord r = new ReservationRecord(Ids.reservation(), elderId, requestId,
                window, minutes, rates, note);
        store.save(r);

        dispatch(r);
        return toResult(r);
    }

    /** 对一条预约执行派单：按排名逐个尝试占用 + 建单。 */
    private void dispatch(ReservationRecord r) {
        // 老人自身冲突 → 整笔失败，保留 NO_CANDIDATE
        List<String> serviceIds = new ArrayList<>(r.minutes().keySet());
        List<CandidateRanker.Ranked> candidates = ranker.rank(
                r.elderId(), serviceIds, r.window(), r.returnedWorkers());
        if (candidates.isEmpty()) {
            r.status("NO_CANDIDATE");
            store.save(r);
            return;
        }

        store.prepareIds();
        for (CandidateRanker.Ranked c : candidates) {
            String assignmentId = Ids.assignment();
            Visit v = r.visit(assignmentId, c.workerId());
            // 保存点语义：先校验这批占用，冲突则换下一候选，不影响已写入数据
            if (!timeResource.check(List.of(v)).isEmpty()) continue;
            try {
                timeResource.lockAll(List.of(v));
            } catch (M2Exception e) {
                continue; // 占用阶段冲突（23P01）回滚到候选保存点，试下一人
            }
            assignmentSink.accept(v); // 指派落库，供 M3 通过 ReservationFacade.assignment 回查
            Order order = workOrder.create(v); // 建单异常由上层整笔回滚
            r.setActive(assignmentId, c.workerId());
            store.setActiveOrder(assignmentId, order.orderId());
            store.save(r);
            return;
        }
        r.status("NO_CANDIDATE");
        store.save(r);
    }

    private SubmitResult toResult(ReservationRecord r) {
        String oid = r.activeAssignmentId() == null ? null : store.activeOrderId(r.activeAssignmentId());
        return new SubmitResult(r, r.activeAssignmentId(), oid, r.workerId());
    }

    private boolean samePayload(ReservationRecord r, QuoteService.Quote q, String note) {
        if (!Objects.equals(r.note(), note)) return false;
        if (r.minutes().size() != q.lines().size()) return false;
        Map<String, BigDecimal> qRates = new LinkedHashMap<>();
        Map<String, Integer> qMinutes = new LinkedHashMap<>();
        for (QuoteService.ServiceLine l : q.lines()) {
            qRates.put(l.serviceId(), l.hourlyRate());
            qMinutes.put(l.serviceId(), l.minutes());
        }
        return qRates.equals(r.rates()) && qMinutes.equals(r.minutes());
    }

    /** 无人预约时，老人在原时间重试。 */
    public SubmitResult retry(String elderId, String reservationId) {
        ReservationRecord r = store.find(reservationId).orElseThrow(() -> new M2Exception(12002));
        if (!r.elderId().equals(elderId)) throw new M2Exception(12003);
        if (!"NO_CANDIDATE".equals(r.status())) throw new M2Exception(12007);
        r.status("PENDING_MATCH");
        store.save(r);
        dispatch(r);
        return toResult(r);
    }

    /** 老人取消未开工预约：释放当前占用与工单。 */
    public ReservationRecord cancel(String elderId, String reservationId, String reason) {
        ReservationRecord r = store.find(reservationId).orElseThrow(() -> new M2Exception(12002));
        if (!r.elderId().equals(elderId)) throw new M2Exception(12003);
        if ("MATCHED".equals(r.status()) && r.activeAssignmentId() != null) {
            String aid = r.activeAssignmentId();
            workOrder.cancel(new Key(Source.RESERVATION, aid), reason);
            releaseBoth(new Key(Source.RESERVATION, aid));
            store.removeActiveOrder(aid, "CANCELLED");
            r.clearActive();
        }
        r.status("CANCELLED");
        store.save(r);
        return r;
    }

    /**
     * 劳务退单并自动重派：取消旧单、释放双方占用，将剩余时间重新匹配（排除该劳务）。
     * 已签到（工单非 PENDING_VISIT）拒绝，返回 12007。
     */
    public SubmitResult giveBack(String workerId, String assignmentId, String reason) {
        String orderId = store.activeOrderId(assignmentId);
        if (orderId == null) throw new M2Exception(12002);
        Order order = workOrder.byOrderId(orderId).orElseThrow(() -> new M2Exception(12002));
        if (order.status() != State.PENDING_VISIT) throw new M2Exception(12007);
        String reservationId = order.visit().sourceId();
        ReservationRecord r = store.find(reservationId).orElseThrow(() -> new M2Exception(12002));
        if (!workerId.equals(r.workerId())) throw new M2Exception(12003);

        workOrder.cancel(new Key(Source.RESERVATION, assignmentId), reason);
        releaseBoth(new Key(Source.RESERVATION, assignmentId));
        store.removeActiveOrder(assignmentId, "RETURNED");
        r.clearActive();
        r.markReturned(workerId);
        store.save(r);

        dispatch(r); // 新 assignmentId 重派，同一预约不再给该劳务
        return toResult(r);
    }

    public ReservationRecord find(String reservationId) {
        return store.find(reservationId).orElseThrow(() -> new M2Exception(12002));
    }

    public List<ReservationRecord> listByElder(String elderId) {
        return store.listByElder(elderId);
    }

    public DispatchStore store() { return store; }
}
