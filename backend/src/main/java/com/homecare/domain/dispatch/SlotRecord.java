package com.homecare.domain.dispatch;

import com.homecare.contract.visit.VisitTypes.*;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 一次上门为双方各锁一行的单方占用记录，对应 m2_time_window_slot。
 * 唯一身份 (sourceType, visitId, ownerRole)，排他以 ownerId + 时间区间为准。
 */
public record SlotRecord(
        Source sourceType,
        String sourceId,
        String visitId,
        String ownerId,
        String ownerRole,
        LocalDate serviceDate,
        LocalTime startTime,
        LocalTime endTime) {

    public SlotKey key() { return new SlotKey(sourceType, visitId, ownerRole); }

    public Window window() { return new Window(serviceDate, startTime, endTime); }

    public boolean overlaps(SlotRecord other) {
        return ownerId.equals(other.ownerId) && window().overlaps(other.window());
    }

    public record SlotKey(Source sourceType, String visitId, String ownerRole) {}
}
