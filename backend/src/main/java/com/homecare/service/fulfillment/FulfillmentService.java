package com.homecare.service.fulfillment;

import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.contract.visit.VisitTypes.Item;
import com.homecare.domain.fulfillment.CaseKind;
import com.homecare.domain.fulfillment.Ids;
import com.homecare.domain.fulfillment.M3Error;
import com.homecare.domain.fulfillment.ServiceCodeCodec;
import com.homecare.domain.fulfillment.Times;
import com.homecare.entity.fulfillment.M3ExceptionEntity;
import com.homecare.entity.fulfillment.M3FulfillmentRecordEntity;
import com.homecare.entity.fulfillment.M3RatingEntity;
import com.homecare.entity.fulfillment.M3WorkOrderEntity;
import com.homecare.mapper.fulfillment.ExceptionMapper;
import com.homecare.mapper.fulfillment.FulfillmentRecordMapper;
import com.homecare.mapper.fulfillment.RatingMapper;
import com.homecare.mapper.fulfillment.WorkOrderMapper;
import com.homecare.controller.fulfillment.PassView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * M3-02 双端履约操作：老人签发服务码、劳务签到/签退、老人确认与评价。
 * 所有状态变更先锁工单行（FOR UPDATE），在事务内复核状态与时间；
 * 服务码核验失败计数独立提交后再返回错误（ADR-004）。
 */
@Service
public class FulfillmentService {
    private static final int MAX_SUMMARY_LENGTH = 2000;
    private static final int MAX_COMMENT_LENGTH = 500;

    private final WorkOrderMapper orders;
    private final FulfillmentRecordMapper records;
    private final ExceptionMapper exceptions;
    private final RatingMapper ratings;
    private final EventRecorder events;
    private final ServiceCodeCodec codec;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final long checkoutGraceMinutes;

    public FulfillmentService(WorkOrderMapper orders, FulfillmentRecordMapper records,
                              ExceptionMapper exceptions, RatingMapper ratings, EventRecorder events,
                              ServiceCodeCodec codec, Clock clock, PlatformTransactionManager txManager,
                              @Value("${homecare.m3.checkout-grace-minutes:15}") long checkoutGraceMinutes) {
        this.orders = orders;
        this.records = records;
        this.exceptions = exceptions;
        this.ratings = ratings;
        this.events = events;
        this.codec = codec;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
        this.checkoutGraceMinutes = Math.max(0L, checkoutGraceMinutes);
    }

    /** 老人为本人待上门工单签发短期服务码；仅返回明文一次。 */
    @Transactional(rollbackFor = Exception.class)
    public PassView issueCode(UserPrincipal current, String orderId) {
        M3WorkOrderEntity order = orders.lockById(orderId);
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        if (!order.elderId.equals(current.userId())) {
            throw M3Error.FORBIDDEN_PARTY.exception();
        }
        if (!"PENDING_VISIT".equals(order.status)) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        Instant now = now();
        Instant end = Times.at(order.serviceDate, order.endTime);
        Instant earliest = Times.at(order.serviceDate, order.startTime)
                .minus(ServiceCodeCodec.ISSUE_EARLY_MINUTES, ChronoUnit.MINUTES);
        if (now.isBefore(earliest) || !now.isBefore(end)) {
            throw M3Error.OUT_OF_WINDOW.exception();
        }
        String code = codec.nextCode();
        Instant expires = now.plus(ServiceCodeCodec.CODE_TTL_MINUTES, ChronoUnit.MINUTES);
        if (expires.isAfter(end)) {
            expires = end;
        }
        int updated = orders.updateCode(orderId, codec.digest(orderId, code), Times.business(expires));
        if (updated != 1) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        return new PassView(code, Times.business(expires));
    }

    /** 劳务凭服务码签到；错误码计数独立于主事务提交。 */
    public M3WorkOrderEntity checkIn(UserPrincipal current, String orderId, String code) {
        try {
            return tx.execute(status -> doCheckIn(current, orderId, code));
        } catch (BadCodeFailure failure) {
            orders.registerWrongCode(orderId, ServiceCodeCodec.MAX_FAILED_ATTEMPTS);
            throw M3Error.INVALID_CODE.exception();
        }
    }

    private M3WorkOrderEntity doCheckIn(UserPrincipal current, String orderId, String code) {
        M3WorkOrderEntity order = orders.lockById(orderId);
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        if (!order.workerId.equals(current.userId())) {
            throw M3Error.FORBIDDEN_PARTY.exception();
        }
        if ("IN_SERVICE".equals(order.status)) {
            throw M3Error.DUPLICATE_CHECK.exception();
        }
        if (!"PENDING_VISIT".equals(order.status)) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        Instant now = now();
        Instant start = Times.at(order.serviceDate, order.startTime);
        Instant end = Times.at(order.serviceDate, order.endTime);
        if (now.isBefore(start) || !now.isBefore(end)) {
            throw M3Error.OUT_OF_WINDOW.exception();
        }
        boolean codeUsable = order.codeDigest != null
                && order.codeExpiresAt != null
                && order.failedAttempts != null
                && order.failedAttempts < ServiceCodeCodec.MAX_FAILED_ATTEMPTS
                && now.isBefore(order.codeExpiresAt.toInstant());
        if (!codeUsable || !codec.matches(orderId, code, order.codeDigest)) {
            throw new BadCodeFailure();
        }
        int updated = orders.markInService(orderId);
        if (updated != 1) {
            throw M3Error.DUPLICATE_CHECK.exception();
        }
        records.markCheckin(orderId, Times.business(now));
        events.append(orderId, "PENDING_VISIT", "IN_SERVICE", current.userId(), "服务码签到", now);
        order.status = "IN_SERVICE";
        order.codeDigest = null;
        order.codeExpiresAt = null;
        order.failedAttempts = 0;
        return order;
    }

    /** 劳务签退：须本人 IN_SERVICE、已到约定结束时刻且说明非空；偏差先记事实再进入 EXCEPTION。 */
    @Transactional(rollbackFor = Exception.class)
    public M3WorkOrderEntity checkOut(UserPrincipal current, String orderId, String summary) {
        String trimmed = summary == null ? "" : summary.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (trimmed.length() > MAX_SUMMARY_LENGTH) {
            trimmed = trimmed.substring(0, MAX_SUMMARY_LENGTH);
        }
        M3WorkOrderEntity order = orders.lockById(orderId);
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        if (!order.workerId.equals(current.userId())) {
            throw M3Error.FORBIDDEN_PARTY.exception();
        }
        if ("PENDING_CONFIRM".equals(order.status) || "COMPLETED".equals(order.status)) {
            throw M3Error.DUPLICATE_CHECK.exception();
        }
        if (!"IN_SERVICE".equals(order.status)) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        Instant now = now();
        Instant start = Times.at(order.serviceDate, order.startTime);
        Instant end = Times.at(order.serviceDate, order.endTime);
        if (now.isBefore(end)) {
            throw M3Error.OUT_OF_WINDOW.exception();
        }
        M3FulfillmentRecordEntity record = records.selectByOrderId(orderId);
        if (record == null || record.checkinAt == null) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        Instant checkin = record.checkinAt.toInstant();
        if (now.isBefore(checkin)) {
            now = checkin;
        }
        long actualMinutes = Math.max(0, Duration.between(checkin, now).toMinutes());
        long lateMinutes = Math.max(0, Duration.between(start, checkin.truncatedTo(ChronoUnit.MINUTES)).toMinutes());
        long overtimeMinutes = Math.max(0, Duration.between(end, now.truncatedTo(ChronoUnit.MINUTES)).toMinutes());
        boolean isOvertime = overtimeMinutes > checkoutGraceMinutes;

        records.markCheckout(orderId, Times.business(now), (int) actualMinutes, trimmed);

        if (lateMinutes > 0 || isOvertime) {
            CaseKind kind = isOvertime ? CaseKind.OVERTIME : CaseKind.LATE;
            List<String> deviations = new ArrayList<>();
            if (lateMinutes > 0) {
                deviations.add("签到晚于约定开始 " + lateMinutes + " 分钟");
            }
            if (isOvertime) {
                deviations.add("签退晚于约定结束 " + overtimeMinutes + " 分钟");
            }
            String reason = String.join("；", deviations);

            M3ExceptionEntity exception = new M3ExceptionEntity();
            exception.caseId = Ids.caseId();
            exception.orderId = orderId;
            exception.kind = kind.name();
            exception.reportedBy = "SYSTEM";
            exception.reason = reason;
            exception.createdAt = Times.business(now);
            exceptions.insert(exception);

            orders.updateStatus(orderId, "EXCEPTION");
            events.append(orderId, "IN_SERVICE", "EXCEPTION", current.userId(), "签退发现偏差：" + reason, now);
            order.status = "EXCEPTION";
        } else {
            orders.updateStatus(orderId, "PENDING_CONFIRM");
            events.append(orderId, "IN_SERVICE", "PENDING_CONFIRM", current.userId(), "正常签退", now);
            order.status = "PENDING_CONFIRM";
        }
        return order;
    }

    /** 老人确认完成：仅 PENDING_CONFIRM 且已有有效签退时可执行。 */
    @Transactional(rollbackFor = Exception.class)
    public M3WorkOrderEntity complete(UserPrincipal current, String orderId) {
        M3WorkOrderEntity order = orders.lockById(orderId);
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        if (!order.elderId.equals(current.userId())) {
            throw M3Error.FORBIDDEN_PARTY.exception();
        }
        if (!"PENDING_CONFIRM".equals(order.status)) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        M3FulfillmentRecordEntity record = records.selectByOrderId(orderId);
        if (record == null || record.checkoutAt == null) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        Instant now = now();
        if (now.isBefore(record.checkoutAt.toInstant())) {
            now = record.checkoutAt.toInstant();
        }
        records.markConfirmed(orderId, Times.business(now));
        orders.updateStatus(orderId, "COMPLETED");
        events.append(orderId, "PENDING_CONFIRM", "COMPLETED", current.userId(), "老人确认完成", now);
        order.status = "COMPLETED";
        return order;
    }

    /** 老人确认完成后评价一次；重复评价保留首次结果并返回 13008。 */
    @Transactional(rollbackFor = Exception.class)
    public void rate(UserPrincipal current, String orderId, Integer rating, String comment) {
        if (rating == null || rating < 1 || rating > 5) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        M3WorkOrderEntity order = orders.lockById(orderId);
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        if (!order.elderId.equals(current.userId())) {
            throw M3Error.FORBIDDEN_PARTY.exception();
        }
        if (!"COMPLETED".equals(order.status)) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        if (ratings.selectByOrderId(orderId) != null) {
            throw M3Error.DUPLICATE_RATING.exception();
        }
        String text = comment == null ? null : comment.trim();
        if (text != null && text.isEmpty()) {
            text = null;
        }
        if (text != null && text.length() > MAX_COMMENT_LENGTH) {
            text = text.substring(0, MAX_COMMENT_LENGTH);
        }
        M3RatingEntity entity = new M3RatingEntity();
        entity.orderId = orderId;
        entity.rating = rating;
        entity.comment = text;
        entity.createdAt = Times.business(now());
        try {
            ratings.insert(entity);
        } catch (DuplicateKeyException duplicate) {
            throw M3Error.DUPLICATE_RATING.exception();
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    /** 服务码无效或失效的内部信号，用于把失败计数更新放到回滚之后独立提交。 */
    private static final class BadCodeFailure extends RuntimeException {
        BadCodeFailure() {
            super(null, null, false, false);
        }
    }
}