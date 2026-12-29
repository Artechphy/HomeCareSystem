package com.homecare.domain.dispatch;

import com.homecare.contract.visit.VisitTypes.*;
import java.time.Instant;
import java.util.*;

/** 预约聚合（内存表示），对应 m2_reservation + m2_reservation_service + 当前指派。 */
public final class ReservationRecord {
    private final String reservationId;
    private final String elderId;
    private final String requestId;
    private final Window window;
    private final Map<String, Integer> minutes;
    private final Map<String, java.math.BigDecimal> rates;
    private final String note;
    private final Instant createdAt;
    private String status = "PENDING_MATCH";
    private String activeAssignmentId;
    private String workerId;
    private final Set<String> returnedWorkers = new HashSet<>();

    public ReservationRecord(String reservationId, String elderId, String requestId, Window window,
                             Map<String, Integer> minutes, Map<String, java.math.BigDecimal> rates, String note) {
        this.reservationId = reservationId;
        this.elderId = elderId;
        this.requestId = requestId;
        this.window = window;
        this.minutes = new LinkedHashMap<>(minutes);
        this.rates = new LinkedHashMap<>(rates);
        this.note = note;
        this.createdAt = Instant.now();
    }

    public String reservationId() { return reservationId; }
    public String elderId() { return elderId; }
    public String requestId() { return requestId; }
    public Window window() { return window; }
    public Map<String, Integer> minutes() { return Collections.unmodifiableMap(minutes); }
    public Map<String, java.math.BigDecimal> rates() { return Collections.unmodifiableMap(rates); }
    public String note() { return note; }
    public Instant createdAt() { return createdAt; }
    public String status() { return status; }
    public void status(String s) { this.status = s; }
    public String activeAssignmentId() { return activeAssignmentId; }
    public String workerId() { return workerId; }
    public Set<String> returnedWorkers() { return Collections.unmodifiableSet(returnedWorkers); }
    public void markReturned(String worker) { returnedWorkers.add(worker); }
    public void setActive(String assignmentId, String worker) {
        this.activeAssignmentId = assignmentId;
        this.workerId = worker;
        this.status = "MATCHED";
    }
    public void clearActive() { this.activeAssignmentId = null; this.workerId = null; }

    /** 构造派单用的 Visit：visitId = assignmentId，sourceId = reservationId。 */
    public Visit visit(String assignmentId, String workerId) {
        List<Item> items = new ArrayList<>();
        minutes.forEach((sid, m) -> items.add(new Item(sid, m)));
        return new Visit(new Key(Source.RESERVATION, assignmentId), reservationId, null,
                elderId, workerId, window, items);
    }
}
