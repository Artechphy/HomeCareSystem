package com.homecare.core.contract.visit;

import java.time.*;
import java.util.*;

public final class VisitTypes {
    private VisitTypes() {}
    public enum Source { RESERVATION, CONTRACT }
    public enum State { PENDING_VISIT, IN_SERVICE, PENDING_CONFIRM, EXCEPTION, COMPLETED, CANCELLED, TERMINATED }
    public record Key(Source sourceType, String visitId) {
        public String idempotencyKey() { return sourceType + ":" + visitId; }
    }
    public record Item(String serviceId, int minutes) {}
    public record Window(LocalDate serviceDate, LocalTime startTime, LocalTime endTime) {
        public Window {
            if (!startTime.isBefore(endTime) || !startTime.equals(startTime.withSecond(0).withNano(0))
                    || !endTime.equals(endTime.withSecond(0).withNano(0))) throw new IllegalArgumentException("12001");
        }
        public boolean overlaps(Window w) {
            return serviceDate.equals(w.serviceDate) && startTime.isBefore(w.endTime) && w.startTime.isBefore(endTime);
        }
    }
    /** sourceId 是预约或合同 ID，visitId 是指派或发生项 ID。 */
    public record Visit(Key key, String sourceId, String planId, String elderId, String workerId,
                        Window window, List<Item> items) {
        public Visit {
            if ((key.sourceType()==Source.CONTRACT)!=(planId!=null)) throw new IllegalArgumentException("13005");
            items=items.stream().sorted(Comparator.comparing(Item::serviceId)).toList();
            if (items.stream().anyMatch(i -> i.minutes()<1 || i.minutes()>1439)
                    || items.stream().map(Item::serviceId).distinct().count()!=items.size()
                    || items.stream().mapToLong(Item::minutes).sum()!=Duration.between(window.startTime(),window.endTime()).toMinutes())
                throw new IllegalArgumentException("12001");
        }
    }
    public record Conflict(Key key, LocalDate date, String reason) {}
    public record Order(String orderId, Visit visit, State status) {}
    public record Evidence(Order order, Instant checkinAt, Instant checkoutAt, Instant confirmedAt,
                           List<String> exceptionKinds, Integer rating) {}
    public record History(double averageStars, int reviews, int completedTogether) {}
    public record ContractSummary(String contractId, String elderId, String workerId, String status,
                                  LocalDate startDate, LocalDate endDate) {}
    public record Contact(String phone, String address) {}
}
