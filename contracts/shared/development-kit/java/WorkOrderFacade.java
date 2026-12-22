package com.homecare.core.contract.visit;

import java.util.*;
import com.homecare.core.contract.visit.VisitTypes.*;

public interface WorkOrderFacade {
    default Order create(Visit visit) { return createAll(List.of(visit)).getFirst(); }
    List<Order> createAll(List<Visit> visits);
    Optional<Order> find(Key key);
    Optional<Order> byOrderId(String orderId);
    void cancel(Key key, String reason);
}
