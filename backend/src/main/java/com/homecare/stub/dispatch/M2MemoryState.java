package com.homecare.stub.dispatch;

import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Order;
import com.homecare.contract.visit.VisitTypes.Visit;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * M2 过渡内存状态（仅作历史参考/非 Spring 生产 Bean）。
 */
public class M2MemoryState {
    /** visitId -> Visit（指派落库替身，供结算扫描与 M3 回查） */
    public final Map<String, Visit> assignments = new LinkedHashMap<>();
    /** Key -> Order（工单替身） */
    public final Map<Key, Order> orders = new LinkedHashMap<>();
    /** orderId -> assignmentId */
    public final Map<String, String> orderToAssignment = new LinkedHashMap<>();
}
