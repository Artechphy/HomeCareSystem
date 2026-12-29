package com.homecare.service.dispatch;

import com.homecare.contract.visit.FulfillmentFacade;
import com.homecare.contract.SettlementRecordDto;
import com.homecare.contract.SettlementRecordDto.*;
import com.homecare.contract.visit.VisitTypes.*;
import com.homecare.domain.dispatch.*;
import com.homecare.repository.dispatch.BillingStore;
import com.homecare.repository.dispatch.InMemoryBillingStore;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

/**
 * M2-04 按次结算（ADR-002：M2 负责按次报酬规则）。
 *
 * <p>每分钟扫描未终结指派，按 Key 读取 M3 履约结果：COMPLETED 且无异常 → 按
 * Σ(约定分钟 × 预约时薪)/60 HALF_UP 至分入账；曾有异常或 TERMINATED → 建 PENDING
 * 待平台复核。按工单与指派分别唯一，重复扫描只返回原记录；取消不结算。</p>
 *
 * <p>持久化通过 {@link BillingStore}：默认内存版供 T01~T11 领域回归，
 * Spring 装配注入 PostgreSQL 版，判定逻辑不变。</p>
 */
public class OnceBillingService {

    private final FulfillmentFacade fulfillment;
    private final BillingStore store;

    /** 结算单，对应 m2_once_settlement。 */
    public static final class OnceSettlement {
        private final String settlementId;
        private final String orderId;
        private final String assignmentId;
        private final String elderId;
        private final String workerId;
        private final String periodLabel;
        private final BigDecimal quotedAmount;
        private BigDecimal amount;
        private String status;
        private String reviewerId;
        private String reviewNote;
        private OffsetDateTime reviewedAt;
        private final OffsetDateTime createdAt;

        public OnceSettlement(String settlementId, String orderId, String assignmentId, String elderId,
                              String workerId, String periodLabel, BigDecimal quotedAmount,
                              BigDecimal amount, String status) {
            this(settlementId, orderId, assignmentId, elderId, workerId, periodLabel, quotedAmount,
                    amount, status, OffsetDateTime.now(ZoneOffset.ofHours(8)));
        }

        public OnceSettlement(String settlementId, String orderId, String assignmentId, String elderId,
                              String workerId, String periodLabel, BigDecimal quotedAmount,
                              BigDecimal amount, String status, OffsetDateTime createdAt) {
            this.settlementId = settlementId; this.orderId = orderId; this.assignmentId = assignmentId;
            this.elderId = elderId; this.workerId = workerId; this.periodLabel = periodLabel;
            this.quotedAmount = quotedAmount; this.amount = amount; this.status = status;
            this.createdAt = createdAt == null ? OffsetDateTime.now(ZoneOffset.ofHours(8)) : createdAt;
        }

        /** 从数据库行还原完整对象（含复核字段）。 */
        public static OnceSettlement restore(String settlementId, String orderId, String assignmentId,
                                             String elderId, String workerId, String periodLabel,
                                             BigDecimal quotedAmount, BigDecimal amount, String status,
                                             String reviewerId, String reviewNote, OffsetDateTime reviewedAt) {
            return restore(settlementId, orderId, assignmentId, elderId, workerId, periodLabel,
                    quotedAmount, amount, status, reviewerId, reviewNote, reviewedAt,
                    OffsetDateTime.now(ZoneOffset.ofHours(8)));
        }

        /** 从数据库行还原完整对象（含复核字段与持久化创建时间）。 */
        public static OnceSettlement restore(String settlementId, String orderId, String assignmentId,
                                             String elderId, String workerId, String periodLabel,
                                             BigDecimal quotedAmount, BigDecimal amount, String status,
                                             String reviewerId, String reviewNote, OffsetDateTime reviewedAt,
                                             OffsetDateTime createdAt) {
            OnceSettlement s = new OnceSettlement(settlementId, orderId, assignmentId, elderId, workerId,
                    periodLabel, quotedAmount, amount, status, createdAt);
            s.reviewerId = reviewerId;
            s.reviewNote = reviewNote;
            s.reviewedAt = reviewedAt;
            return s;
        }

        /** 平台复核结果写入对象（随后由 BillingStore.save 持久化）。 */
        public void applyReview(BigDecimal newAmount, String newStatus, String reviewer, String note,
                                OffsetDateTime at) {
            this.amount = newAmount;
            this.status = newStatus;
            this.reviewerId = reviewer;
            this.reviewNote = note;
            this.reviewedAt = at;
        }

        public String settlementId() { return settlementId; }
        public String orderId() { return orderId; }
        public String assignmentId() { return assignmentId; }
        public String elderId() { return elderId; }
        public String workerId() { return workerId; }
        public String periodLabel() { return periodLabel; }
        public BigDecimal quotedAmount() { return quotedAmount; }
        public BigDecimal amount() { return amount; }
        public String status() { return status; }
        public String reviewerId() { return reviewerId; }
        public String reviewNote() { return reviewNote; }
        public OffsetDateTime reviewedAt() { return reviewedAt; }
        public OffsetDateTime createdAt() { return createdAt; }
        public SettlementRecordDto toDto() {
            return new SettlementRecordDto(settlementId, SettlementType.ONCE_ORDER, orderId,
                    elderId, workerId, periodLabel, amount, SettlementStatus.valueOf(status),
                    createdAt);
        }
    }

    /** 领域回归用：内存仓储。 */
    public OnceBillingService(FulfillmentFacade fulfillment) {
        this(fulfillment, new InMemoryBillingStore());
    }

    public OnceBillingService(FulfillmentFacade fulfillment, BillingStore store) {
        this.fulfillment = fulfillment;
        this.store = store;
    }

    /**
     * 扫描一条指派并生成/返回结算。幂等：同 assignment 已处理直接返回原记录。
     */
    public OnceSettlement settle(Visit visit, String orderId, String assignmentId,
                                 Map<String, BigDecimal> rates, boolean cancelled) {
        if (cancelled) throw new M2Exception(12007);
        Optional<OnceSettlement> existing = store.byAssignment(assignmentId);
        if (existing.isPresent()) return existing.get();

        BigDecimal quote = quote(visit, rates);
        Optional<Evidence> ev = fulfillment.evidence(visit.key());
        if (ev.isEmpty()) throw new M2Exception(12007); // 尚未产生履约结果，下次再扫
        Evidence e = ev.get();
        boolean abnormal = !e.exceptionKinds().isEmpty() || e.order().status() == State.TERMINATED;
        boolean completed = e.order().status() == State.COMPLETED;
        String status = (completed && !abnormal) ? "RECORDED" : "PENDING";
        BigDecimal amount = quote;

        store.prepareIds();
        OnceSettlement s = new OnceSettlement(Ids.settlement(), orderId, assignmentId,
                visit.elderId(), visit.workerId(), visit.window().serviceDate() + " 按次",
                quote, amount, status);
        store.save(s);
        return s;
    }

    /** 平台复核：同额置 RECORDED，改额置 ADJUSTED（需审阅人与依据），禁止重复调整已结记录。 */
    public OnceSettlement review(String settlementId, BigDecimal amount, String reviewerId, String reason) {
        OnceSettlement s = store.bySettlementId(settlementId).orElseThrow(() -> new M2Exception(12002));
        if ("RECORDED".equals(s.status()) || "ADJUSTED".equals(s.status())) throw new M2Exception(12007);
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) throw new M2Exception(12007);
        if (amount.compareTo(s.quotedAmount()) == 0) {
            s.applyReview(amount, "RECORDED", null, null, null);
        } else {
            if (reviewerId == null || reason == null || reason.isBlank()) throw new M2Exception(12007);
            s.applyReview(amount, "ADJUSTED", reviewerId, reason, OffsetDateTime.now(ZoneOffset.ofHours(8)));
        }
        store.save(s);
        return s;
    }

    /** Σ(约定分钟 × 预约时薪)/60，最后 HALF_UP 至分。 */
    private BigDecimal quote(Visit visit, Map<String, BigDecimal> rates) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Item item : visit.items()) {
            BigDecimal rate = rates.get(item.serviceId());
            if (rate == null) throw new M2Exception(12006);
            sum = sum.add(rate.multiply(BigDecimal.valueOf(item.minutes())));
        }
        return sum.divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    public List<OnceSettlement> listAll() { return store.settlements(); }
    public OnceSettlement byOrder(String orderId) { return store.byOrder(orderId).orElse(null); }
}
