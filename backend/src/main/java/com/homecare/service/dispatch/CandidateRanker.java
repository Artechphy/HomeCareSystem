package com.homecare.service.dispatch;

import com.homecare.auth.RoleCode;
import com.homecare.contract.visit.FulfillmentFacade;
import com.homecare.contract.M1PlatformFacade;
import com.homecare.contract.UserSummaryDto;
import com.homecare.contract.visit.VisitTypes.*;
import com.homecare.domain.dispatch.M2Exception;
import com.homecare.domain.dispatch.SlotRecord;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * M2-02 候选排序（ADR-005）：先硬过滤，再确定性打分排序。
 *
 * <p>硬约束：具备全部服务技能、账号可接单（由 M1 过滤 ACTIVE）、可用时段完整覆盖预约窗口、
 * 与老人及劳务既有占用无冲突、未被本预约退单。软排序：score = 50R + 30F + 20L，
 * 同分按服务日及前六日负载分钟少者在前，再按 workerId 升序，保证固定输入可复现。</p>
 */
public class CandidateRanker {

    private final M1PlatformFacade platform;
    private final FulfillmentFacade fulfillment;
    private final TimeResourceService timeResource;

    public CandidateRanker(M1PlatformFacade platform, FulfillmentFacade fulfillment, TimeResourceService timeResource) {
        this.platform = platform;
        this.fulfillment = fulfillment;
        this.timeResource = timeResource;
    }

    public record Ranked(String workerId, BigDecimal score, String reason, long loadMinutes) {}

    /**
     * @param elderId    老人
     * @param serviceIds 本预约的服务项目（全部需具备）
     * @param window     预约窗口
     * @param returned   已被本预约退单、需排除的劳务
     */
    public List<Ranked> rank(String elderId, List<String> serviceIds, Window window, Set<String> returned) {
        // 1. 技能交集：对每个服务取 ACTIVE 且具备技能的人员，再取交集
        Set<String> candidates = null;
        for (String sid : serviceIds) {
            Set<String> workers = new HashSet<>();
            for (UserSummaryDto u : platform.listActiveWorkersByServiceId(sid)) workers.add(u.userId());
            candidates = candidates == null ? workers : intersection(candidates, workers);
            if (candidates.isEmpty()) return List.of();
        }
        if (candidates == null) return List.of();

        // 2. 硬过滤：排除退单人员、可用时长不足、占用冲突
        List<Ranked> ranked = new ArrayList<>();
        for (String workerId : candidates) {
            if (returned.contains(workerId)) continue;
            if (!timeResource.canCover(workerId, window)) continue;
            if (timeResource.hasOverlap(workerId, window)) continue;
            long load = loadMinutes(workerId, window.serviceDate());
            History h = fulfillment.history(elderId, workerId);
            double R = h.reviews() > 0 ? h.averageStars() / 5.0 : 0.8;
            double F = Math.min(1.0, h.completedTogether() / 3.0);
            double L = 1.0 - Math.min(1.0, load / 3360.0);
            BigDecimal score = BigDecimal.valueOf(50 * R + 30 * F + 20 * L)
                    .setScale(3, RoundingMode.HALF_UP);
            String reason = String.format("R=%.3f,F=%.3f,L=%.3f,load=%d,reviews=%d,together=%d",
                    R, F, L, load, h.reviews(), h.completedTogether());
            ranked.add(new Ranked(workerId, score, reason, load));
        }

        // 3. 确定性排序：分数降序 → 负载升序 → workerId 升序
        ranked.sort(Comparator.comparing(Ranked::score).reversed()
                .thenComparingLong(Ranked::loadMinutes)
                .thenComparing(Ranked::workerId));
        return ranked;
    }

    /** 服务日及前六个日历日的有效占用分钟之和（归一化尺度 3360 = 7×8h）。 */
    private long loadMinutes(String workerId, LocalDate serviceDate) {
        long sum = 0;
        for (int i = 0; i < 7; i++) {
            LocalDate d = serviceDate.minusDays(i);
            for (SlotRecord s : timeResource.slots(workerId, d)) {
                sum += java.time.Duration.between(s.startTime(), s.endTime()).toMinutes();
            }
        }
        return sum;
    }

    private static Set<String> intersection(Set<String> a, Set<String> b) {
        Set<String> out = new HashSet<>(a);
        out.retainAll(b);
        return out;
    }
}
