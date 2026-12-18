package com.homecare.m2.stub;

import com.homecare.core.contract.visit.VisitTypes.Key;
import com.homecare.core.contract.visit.VisitTypes.Order;
import com.homecare.core.contract.visit.VisitTypes.Visit;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * M2 运行时内存状态：在未接数据库 / M3 未接入时承载指派与工单映射。
 *
 * <p>这是工程化装配的过渡层——领域内核（service）仍以纯 Java 方式工作，保证既有
 * T01~T11 断言可独立回归；本状态把领域结果暴露给 Controller 与结算扫描任务。
 * 接入 PostgreSQL 与 M3 真模块后，可替换为对应 Mapper / Facade 查询。</p>
 */
@Component
public class M2MemoryState {
    /** visitId -> Visit（指派落库替身，供结算扫描与 M3 回查） */
    public final Map<String, Visit> assignments = new LinkedHashMap<>();
    /** Key -> Order（工单替身） */
    public final Map<Key, Order> orders = new LinkedHashMap<>();
    /** orderId -> assignmentId */
    public final Map<String, String> orderToAssignment = new LinkedHashMap<>();
}
