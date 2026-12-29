package com.homecare.service.platform;

import com.homecare.auth.AuthContext;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.auth.UserStatus;
import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.contract.visit.VisitContactFacade;
import com.homecare.contract.visit.VisitTypes.Contact;
import com.homecare.contract.visit.VisitTypes.Order;
import com.homecare.contract.visit.VisitTypes.State;
import com.homecare.contract.visit.WorkOrderFacade;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 受限上门资料读服务（独立于 M1PlatformFacade，避免 M1 <-> M3 注入环）。
 * 仅允许当次指派的 ACTIVE 劳务在服务当天且工单处于 PENDING_VISIT 或 IN_SERVICE 时读取必要地址与电话。
 */
@Service
public class VisitContactService implements VisitContactFacade {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final ObjectProvider<WorkOrderFacade> workOrders;
    private final UserDirectory users;
    private final ObjectProvider<Clock> clockProvider;

    public VisitContactService(ObjectProvider<WorkOrderFacade> workOrders, UserDirectory users,
                               ObjectProvider<Clock> clockProvider) {
        this.workOrders = workOrders;
        this.users = users;
        this.clockProvider = clockProvider;
    }

    @Override
    public Contact requireForCurrentWorker(String orderId) {
        return requireForWorker(AuthContext.requireCurrentUser(), orderId);
    }

    Contact requireForWorker(UserPrincipal current, String orderId) {
        if (current.role() != RoleCode.WORKER) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (current.status() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.USER_PAUSED);
        }
        if (orderId == null || orderId.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        WorkOrderFacade facade = workOrders.getIfAvailable();
        if (facade == null) {
            throw M1Error.PROVIDER_UNAVAILABLE.exception();
        }
        Order order = facade.byOrderId(orderId.trim())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!current.userId().equals(order.visit().workerId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (order.status() != State.PENDING_VISIT && order.status() != State.IN_SERVICE) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        Clock clock = clockProvider.getIfAvailable(() -> Clock.system(BUSINESS_ZONE));
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        if (!today.equals(order.visit().window().serviceDate())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        Contact contact = users.readElderContact(order.visit().elderId());
        if (contact.phone() == null || contact.phone().isBlank()
                || contact.address() == null || contact.address().isBlank()) {
            throw M1Error.CONTACT_INCOMPLETE.exception();
        }
        return contact;
    }
}
