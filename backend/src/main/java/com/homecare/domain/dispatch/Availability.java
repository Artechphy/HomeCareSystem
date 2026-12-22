package com.homecare.domain.dispatch;

import java.time.LocalDate;
import java.time.LocalTime;

/** 劳务发布的单日可接单时段，对应 m2_availability。 */
public record Availability(
        String availabilityId,
        String workerId,
        LocalDate serviceDate,
        LocalTime startTime,
        LocalTime endTime) {

    public Availability {
        if (!startTime.isBefore(endTime)
                || !startTime.equals(startTime.withSecond(0).withNano(0))
                || !endTime.equals(endTime.withSecond(0).withNano(0))) {
            throw new M2Exception(12001);
        }
    }

    public boolean overlaps(Availability other) {
        return workerId.equals(other.workerId) && serviceDate.equals(other.serviceDate)
                && startTime.isBefore(other.endTime) && other.startTime.isBefore(endTime);
    }

    /** 连续或重叠区间的合并（左闭右开）：返回合并后的新区间列表。 */
    public static java.util.List<Availability> merge(java.util.List<Availability> sorted) {
        java.util.List<Availability> out = new java.util.ArrayList<>();
        for (Availability a : sorted) {
            if (out.isEmpty()) { out.add(a); continue; }
            Availability last = out.get(out.size() - 1);
            if (last.workerId.equals(a.workerId) && last.serviceDate.equals(a.serviceDate)
                    && !a.startTime.isAfter(last.endTime)) {
                LocalTime end = a.endTime.isAfter(last.endTime) ? a.endTime : last.endTime;
                out.set(out.size() - 1, new Availability(last.availabilityId, last.workerId,
                        last.serviceDate, last.startTime, end));
            } else {
                out.add(a);
            }
        }
        return out;
    }

    /** 合并后的区间是否完整覆盖给定窗口。 */
    public static boolean covers(java.util.List<Availability> merged, com.homecare.contract.visit.VisitTypes.Window w) {
        for (Availability a : merged) {
            if (a.serviceDate.equals(w.serviceDate()) && !a.startTime.isAfter(w.startTime())
                    && !a.endTime.isBefore(w.endTime())) {
                return true;
            }
        }
        return false;
    }
}
