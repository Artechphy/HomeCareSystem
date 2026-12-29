package com.homecare.service.fulfillment;

import com.homecare.contract.visit.VisitTypes;
import com.homecare.domain.fulfillment.CaseKind;
import com.homecare.domain.fulfillment.ReviewDecision;
import com.homecare.domain.fulfillment.Times;
import com.homecare.entity.fulfillment.M3ExceptionEntity;
import com.homecare.entity.fulfillment.M3FulfillmentRecordEntity;
import com.homecare.entity.fulfillment.M3RatingEntity;
import com.homecare.entity.fulfillment.M3TransitionEntity;
import com.homecare.entity.fulfillment.M3WorkOrderEntity;
import com.homecare.entity.fulfillment.M3WorkOrderServiceEntity;
import com.homecare.mapper.fulfillment.RatingMapper;
import com.homecare.mapper.fulfillment.WorkOrderServiceMapper;
import com.homecare.controller.fulfillment.AuditView;
import com.homecare.controller.fulfillment.CaseView;
import com.homecare.controller.fulfillment.RecordView;
import com.homecare.controller.fulfillment.VisitView;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 实体到接口视图的组装，统一把时刻换算为 +08:00 偏移。 */
@Component
public class OrderViewAssembler {
    private final WorkOrderServiceMapper orderServices;
    private final RatingMapper ratings;

    public OrderViewAssembler(WorkOrderServiceMapper orderServices, RatingMapper ratings) {
        this.orderServices = orderServices;
        this.ratings = ratings;
    }

    public VisitView toVisitView(M3WorkOrderEntity order) {
        return toVisitView(order, orderServices.listByOrderId(order.orderId));
    }

    public List<VisitView> toVisitViews(List<M3WorkOrderEntity> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<String> ids = orders.stream().map(o -> o.orderId).toList();
        Map<String, List<M3WorkOrderServiceEntity>> grouped = orderServices.listByOrderIds(ids).stream()
                .collect(Collectors.groupingBy(item -> item.orderId));
        return orders.stream()
                .map(order -> toVisitView(order, grouped.getOrDefault(order.orderId, List.of())))
                .toList();
    }

    private VisitView toVisitView(M3WorkOrderEntity order, List<M3WorkOrderServiceEntity> items) {
        List<VisitView.ItemView> itemViews = items.stream()
                .map(item -> new VisitView.ItemView(item.serviceId, item.minutes, item.serviceName))
                .toList();
        return new VisitView(
                order.orderId,
                VisitTypes.Source.valueOf(order.sourceType),
                order.sourceId,
                order.visitId,
                order.planId,
                VisitTypes.State.valueOf(order.status),
                itemViews,
                order.elderId,
                order.workerId,
                order.serviceDate,
                order.startTime,
                order.endTime);
    }

    public RecordView toRecordView(M3WorkOrderEntity order, M3FulfillmentRecordEntity record, M3RatingEntity rating) {
        M3RatingEntity effectiveRating = rating != null ? rating : ratings.selectByOrderId(order.orderId);
        return new RecordView(
                record == null ? null : record.recordId,
                order.orderId,
                record == null ? null : Times.business(record.checkinAt),
                record == null ? null : Times.business(record.checkoutAt),
                record == null ? null : record.actualMinutes,
                record == null ? null : record.summary,
                record == null ? null : Times.business(record.confirmedAt),
                effectiveRating == null ? null : effectiveRating.rating,
                effectiveRating == null ? null : effectiveRating.comment);
    }

    public AuditView toAuditView(M3TransitionEntity event) {
        return new AuditView(
                event.fromStatus == null ? null : VisitTypes.State.valueOf(event.fromStatus),
                VisitTypes.State.valueOf(event.toStatus),
                event.actorId,
                event.reason,
                Times.business(event.createdAt));
    }

    public CaseView toCaseView(M3ExceptionEntity entity) {
        return new CaseView(
                entity.caseId,
                entity.orderId,
                CaseKind.valueOf(entity.kind),
                entity.reason,
                entity.reportedBy,
                Times.business(entity.createdAt),
                entity.decision == null ? null : ReviewDecision.valueOf(entity.decision),
                entity.reviewerId,
                entity.reviewNote,
                Times.business(entity.reviewedAt));
    }
}