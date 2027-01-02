package com.homecare.service.fulfillment;

import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.common.api.PageResult;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.contract.visit.TimeResourceFacade;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.State;
import com.homecare.domain.fulfillment.CaseKind;
import com.homecare.domain.fulfillment.Ids;
import com.homecare.domain.fulfillment.M3Error;
import com.homecare.domain.fulfillment.ReviewDecision;
import com.homecare.domain.fulfillment.Times;
import com.homecare.entity.fulfillment.M3ExceptionEntity;
import com.homecare.entity.fulfillment.M3FulfillmentRecordEntity;
import com.homecare.entity.fulfillment.M3WorkOrderEntity;
import com.homecare.mapper.fulfillment.ExceptionMapper;
import com.homecare.mapper.fulfillment.FulfillmentRecordMapper;
import com.homecare.mapper.fulfillment.WorkOrderMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * M3-03 异常登记与平台裁决：老人、劳务、管理员登记异常事实，管理员裁决退回待确认或终止。
 */
@Service
public class ExceptionService {
    private static final int MAX_TEXT_LENGTH = 1000;

    private final WorkOrderMapper orders;
    private final FulfillmentRecordMapper records;
    private final ExceptionMapper exceptions;
    private final EventRecorder events;
    private final TimeResourceFacade timeResources;
    private final Clock clock;
    private final TransactionTemplate tx;

    public ExceptionService(WorkOrderMapper orders, FulfillmentRecordMapper records, ExceptionMapper exceptions,
                            EventRecorder events, TimeResourceFacade timeResources, Clock clock,
                            PlatformTransactionManager txManager) {
        this.orders = orders;
        this.records = records;
        this.exceptions = exceptions;
        this.events = events;
        this.timeResources = timeResources;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
    }

    /** 老人、被指派劳务或管理员登记异常；同单存在未决异常时拒绝。 */
    @Transactional(rollbackFor = Exception.class)
    public M3ExceptionEntity report(UserPrincipal current, String orderId, CaseKind kind, String reason) {
        if (kind == null || reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        String trimmed = trim(reason, MAX_TEXT_LENGTH);
        M3WorkOrderEntity order = orders.lockById(orderId);
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        boolean admin = current.role() == RoleCode.ADMIN;
        if (!admin && !current.userId().equals(order.elderId) && !current.userId().equals(order.workerId)) {
            throw M3Error.FORBIDDEN_PARTY.exception();
        }
        boolean reportable = State.PENDING_VISIT.name().equals(order.status)
                || State.IN_SERVICE.name().equals(order.status)
                || State.PENDING_CONFIRM.name().equals(order.status);
        if (!reportable || exceptions.selectOpenByOrderId(orderId) != null) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        Instant now = now();
        M3ExceptionEntity entity = new M3ExceptionEntity();
        entity.caseId = Ids.caseId();
        entity.orderId = orderId;
        entity.kind = kind.name();
        entity.reportedBy = current.userId();
        entity.reason = trimmed;
        entity.createdAt = Times.business(now);
        exceptions.insert(entity);

        orders.updateStatus(orderId, State.EXCEPTION.name());
        events.append(orderId, order.status, State.EXCEPTION.name(), current.userId(),
                "登记异常[" + kind.name() + "]：" + trimmed, now);
        return entity;
    }

    /** 分页查看异常事件：老人/劳务仅见参与工单，管理员见全部。 */
    @Transactional(readOnly = true)
    public PageResult<M3ExceptionEntity> list(UserPrincipal current, String orderId, int page, int pageSize) {
        boolean restricted = current.role() != RoleCode.ADMIN;
        long total = exceptions.countFiltered(orderId, restricted, current.userId());
        if (total == 0) {
            return new PageResult<>(List.of(), 0, page, pageSize);
        }
        int offset = Math.max(0, (page - 1) * pageSize);
        List<M3ExceptionEntity> items = exceptions.selectPageFiltered(orderId, restricted, current.userId(), pageSize, offset);
        return new PageResult<>(items, total, page, pageSize);
    }

    /** 管理员裁决未决异常：TO_CONFIRM 需完整签到签退凭证；TERMINATE 不需凭证且不补造时长。 */
    @Transactional(rollbackFor = Exception.class)
    public M3ExceptionEntity resolve(UserPrincipal current, String caseId, ReviewDecision decision, String note) {
        if (decision == null || note == null || note.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        String trimmed = trim(note, MAX_TEXT_LENGTH);
        M3ExceptionEntity found = exceptions.selectByCaseId(caseId);
        if (found == null) {
            throw M3Error.CASE_NOT_FOUND.exception();
        }
        M3WorkOrderEntity order = orders.lockById(found.orderId);
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        M3ExceptionEntity entity = exceptions.lockByCaseId(caseId);
        if (entity == null) {
            throw M3Error.CASE_NOT_FOUND.exception();
        }
        if (entity.decision != null || !State.EXCEPTION.name().equals(order.status)) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        State target;
        if (decision == ReviewDecision.TO_CONFIRM) {
            M3FulfillmentRecordEntity record = records.selectByOrderId(order.orderId);
            boolean complete = record != null
                    && record.checkinAt != null
                    && record.checkoutAt != null
                    && record.actualMinutes != null
                    && record.summary != null
                    && !record.summary.isBlank();
            if (!complete) {
                throw M3Error.EVIDENCE_INCOMPLETE.exception();
            }
            target = State.PENDING_CONFIRM;
        } else {
            target = State.TERMINATED;
        }
        Instant now = now();
        int updated = exceptions.decide(caseId, decision.name(), current.userId(), trimmed, Times.business(now));
        if (updated != 1) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        orders.updateStatus(order.orderId, target.name());
        if (target == State.TERMINATED) {
            timeResources.release(new Key(Source.valueOf(order.sourceType), order.visitId));
        }
        events.append(order.orderId, State.EXCEPTION.name(), target.name(), current.userId(),
                "平台裁决[" + decision.name() + "]：" + trimmed, now);
        entity.decision = decision.name();
        entity.reviewerId = current.userId();
        entity.reviewNote = trimmed;
        entity.reviewedAt = Times.business(now);
        return entity;
    }

    /**
     * 扫描已过服务窗口仍待上门（PENDING_VISIT）的工单，登记 ABSENT 并进入 EXCEPTION。
     * 由定时任务或联调/测试显式触发；返回本次新登记缺勤数量。
     */
    public int sweepAbsent() {
        Instant now = now();
        List<M3WorkOrderEntity> pending = orders.selectPendingVisit();
        int registered = 0;
        for (M3WorkOrderEntity order : pending) {
            Instant end = Times.at(order.serviceDate, order.endTime);
            if (now.isBefore(end)) {
                continue;
            }
            try {
                Boolean done = tx.execute(status -> registerAbsent(order.orderId, now));
                if (Boolean.TRUE.equals(done)) {
                    registered++;
                }
            } catch (DataIntegrityViolationException concurrent) {
                // 并发登记了未决异常，下一轮扫描按最新状态处理。
            }
        }
        return registered;
    }

    private boolean registerAbsent(String orderId, Instant now) {
        M3WorkOrderEntity order = orders.lockById(orderId);
        if (order == null || !State.PENDING_VISIT.name().equals(order.status)) {
            return false;
        }
        if (exceptions.selectOpenByOrderId(orderId) != null) {
            return false;
        }
        M3ExceptionEntity entity = new M3ExceptionEntity();
        entity.caseId = Ids.caseId();
        entity.orderId = orderId;
        entity.kind = CaseKind.ABSENT.name();
        entity.reportedBy = "SYSTEM";
        entity.reason = "至服务窗口结束仍未签到";
        entity.createdAt = Times.business(now);
        exceptions.insert(entity);
        orders.updateStatus(orderId, State.EXCEPTION.name());
        events.append(orderId, State.PENDING_VISIT.name(), State.EXCEPTION.name(), "SYSTEM", "超时未签到，登记缺勤", now);
        return true;
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    private static String trim(String value, int limit) {
        String trimmed = value.trim();
        return trimmed.length() > limit ? trimmed.substring(0, limit) : trimmed;
    }
}