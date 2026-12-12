package com.homecare.m2.service;

import com.homecare.core.contract.visit.FulfillmentFacade;
import com.homecare.core.contract.SettlementRecordDto;
import com.homecare.core.contract.SettlementRecordDto.*;
import com.homecare.core.contract.visit.VisitTypes.*;
import com.homecare.m2.domain.*;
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
 */
public class OnceBillingService {

    private final FulfillmentFacade fulfillment;
    private final Map<String, OnceSettlement> byAssignment = new LinkedHashMap<>();
    private final Map<String, OnceSettlement> byOrder = new HashMap<>();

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

        OnceSettlement(String settlementId, String orderId, String assignmentId, String elderId,
                       String workerId, String periodLabel, BigDecimal quotedAmount, BigDecimal amount, String status) {
            this.settlementId = settlementId; this.orderId = orderId; this.assignmentId = assignmentId;
            this.elderId = elderId; this.workerId = workerId; this.periodLabel = periodLabel;
            this.quotedAmount = quotedAmount; this.amount = amount; this.status = status;
        }
        public String settlementId() { return settlementId; }
        public String orderId() { return orderId; }
        public String assignmentId() { return assignmentId; }
        public BigDecimal amount() { return amount; }
        public String status() { return status; }
        public String reviewerId() { return reviewerId; }
        public String reviewNote() { return reviewNote; }
        public SettlementRecordDto toDto() {
            return new SettlementRecordDto(settlementId, SettlementType.ONCE_ORDER, orderId,
                    elderId, workerId, periodLabel, amount, SettlementStatus.valueOf(status),
                    OffsetDateTime.now(ZoneOffset.ofHours(8)));
        }
    }

    public OnceBillingService(FulfillmentFacade fulfillment) { this.fulfillment = fulfillment; }

    /**
     * 扫描一条指派并生成/返回结算。幂等：同 assignment 已处理直接返回原记录。
     *
     * @param visit      指派对应的上门（含服务明细）
     * @param orderId    M3 工单号
     * @param assignmentId 指派号
     * @param rates      每项服务的预约锁定时薪
     * @param cancelled  预约是否已取消（取消不结算）
     */
    public OnceSettlement settle(Visit visit, String orderId, String assignmentId,
                                 Map<String, BigDecimal> rates, boolean cancelled) {
        if (cancelled) throw new M2Exception(12007);
        if (byAssignment.containsKey(assignmentId)) return byAssignment.get(assignmentId);

        BigDecimal quote = quote(visit, rates);
        Optional<Evidence> ev = fulfillment.evidence(visit.key());
        if (ev.isEmpty()) throw new M2Exception(12007); // 尚未产生履约结果，下次再扫
        Evidence e = ev.get();
        boolean abnormal = !e.exceptionKinds().isEmpty() || e.order().status() == State.TERMINATED;
        boolean completed = e.order().status() == State.COMPLETED;
        String status = (completed && !abnormal) ? "RECORDED" : "PENDING";
        BigDecimal amount = (completed && !abnormal) ? quote : quote;

        OnceSettlement s = new OnceSettlement(Ids.settlement(), orderId, assignmentId,
                visit.elderId(), visit.workerId(), visit.window().serviceDate() + " 按次",
                quote, amount, status);
        byAssignment.put(assignmentId, s);
        byOrder.put(orderId, s);
        return s;
    }

    /** 平台复核：同额置 RECORDED，改额置 ADJUSTED（需审阅人与依据），禁止重复调整已结记录。 */
    public OnceSettlement review(String settlementId, BigDecimal amount, String reviewerId, String reason) {
        OnceSettlement s = byAssignment.values().stream()
                .filter(x -> x.settlementId().equals(settlementId)).findFirst()
                .orElseThrow(() -> new M2Exception(12002));
        if ("RECORDED".equals(s.status) || "ADJUSTED".equals(s.status)) throw new M2Exception(12007);
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) throw new M2Exception(12007);
        if (amount.compareTo(s.quotedAmount) == 0) {
            s.amount = amount; s.status = "RECORDED";
        } else {
            if (reviewerId == null || reason == null || reason.isBlank()) throw new M2Exception(12007);
            s.amount = amount; s.status = "ADJUSTED";
            s.reviewerId = reviewerId; s.reviewNote = reason;
            s.reviewedAt = OffsetDateTime.now(ZoneOffset.ofHours(8));
        }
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

    public List<OnceSettlement> listAll() { return new ArrayList<>(byAssignment.values()); }
    public OnceSettlement byOrder(String orderId) { return byOrder.get(orderId); }
}
