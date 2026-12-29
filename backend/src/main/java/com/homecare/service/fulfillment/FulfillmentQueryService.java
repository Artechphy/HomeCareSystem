package com.homecare.service.fulfillment;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.homecare.common.api.PageResult;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.contract.visit.FulfillmentFacade;
import com.homecare.contract.visit.VisitTypes.Evidence;
import com.homecare.contract.visit.VisitTypes.History;
import com.homecare.contract.visit.VisitTypes.Item;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Order;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.State;
import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.contract.visit.VisitTypes.Window;
import com.homecare.domain.fulfillment.M3Error;
import com.homecare.entity.fulfillment.M3ExceptionEntity;
import com.homecare.entity.fulfillment.M3FulfillmentRecordEntity;
import com.homecare.entity.fulfillment.M3RatingEntity;
import com.homecare.entity.fulfillment.M3TransitionEntity;
import com.homecare.entity.fulfillment.M3WorkOrderEntity;
import com.homecare.mapper.fulfillment.ExceptionMapper;
import com.homecare.mapper.fulfillment.FulfillmentRecordMapper;
import com.homecare.mapper.fulfillment.RatingMapper;
import com.homecare.mapper.fulfillment.TransitionMapper;
import com.homecare.mapper.fulfillment.WorkOrderMapper;
import com.homecare.mapper.fulfillment.WorkOrderServiceMapper;
import com.homecare.controller.fulfillment.AuditView;
import com.homecare.controller.fulfillment.RecordView;
import com.homecare.controller.fulfillment.VisitView;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * M3-04 履约凭证查询、评价与统计：对外实现 FulfillmentFacade，并为 /api/m3 提供只读查询。
 */
@Service
public class FulfillmentQueryService implements FulfillmentFacade {
    private final WorkOrderMapper orders;
    private final WorkOrderServiceMapper orderServices;
    private final FulfillmentRecordMapper records;
    private final ExceptionMapper exceptions;
    private final TransitionMapper transitions;
    private final RatingMapper ratings;
    private final OrderViewAssembler views;

    public FulfillmentQueryService(WorkOrderMapper orders, WorkOrderServiceMapper orderServices,
                                   FulfillmentRecordMapper records, ExceptionMapper exceptions,
                                   TransitionMapper transitions, RatingMapper ratings, OrderViewAssembler views) {
        this.orders = orders;
        this.orderServices = orderServices;
        this.records = records;
        this.exceptions = exceptions;
        this.transitions = transitions;
        this.ratings = ratings;
        this.views = views;
    }

    // ---------- FulfillmentFacade ----------

    @Override
    public Optional<Evidence> evidence(Key key) {
        if (key == null) {
            return Optional.empty();
        }
        M3WorkOrderEntity order = orders.selectBySourceVisit(key.sourceType().name(), key.visitId());
        return order == null ? Optional.empty() : Optional.of(toEvidence(order));
    }

    @Override
    public List<Evidence> contractEvidence(String contractId, LocalDate fromInclusive, LocalDate toExclusive) {
        if (contractId == null || fromInclusive == null || toExclusive == null
                || !fromInclusive.isBefore(toExclusive)) {
            return List.of();
        }
        return orders.selectContractBetween(contractId, fromInclusive, toExclusive).stream()
                .map(this::toEvidence)
                .toList();
    }

    @Override
    public History history(String elderId, String workerId) {
        if (workerId == null) {
            return new History(0.0, 0, 0);
        }
        Double average = ratings.averageWorkerRating(workerId);
        int reviews = ratings.countWorkerRatings(workerId);
        int together = elderId == null ? 0 : ratings.countCompletedTogether(workerId, elderId);
        return new History(average == null || reviews == 0 ? 0.0 : average, reviews, together);
    }

    private Evidence toEvidence(M3WorkOrderEntity order) {
        M3FulfillmentRecordEntity record = records.selectByOrderId(order.orderId);
        List<String> kinds = exceptions.listByOrderId(order.orderId).stream()
                .map(entity -> entity.kind)
                .distinct()
                .toList();
        M3RatingEntity rating = ratings.selectByOrderId(order.orderId);
        return new Evidence(
                toOrder(order),
                record == null || record.checkinAt == null ? null : record.checkinAt.toInstant(),
                record == null || record.checkoutAt == null ? null : record.checkoutAt.toInstant(),
                record == null || record.confirmedAt == null ? null : record.confirmedAt.toInstant(),
                kinds,
                rating == null ? null : rating.rating);
    }

    public Order toOrder(M3WorkOrderEntity entity) {
        List<Item> items = orderServices.listByOrderId(entity.orderId).stream()
                .map(row -> new Item(row.serviceId, row.minutes))
                .toList();
        Visit visit = new Visit(
                new Key(Source.valueOf(entity.sourceType), entity.visitId),
                entity.sourceId,
                entity.planId,
                entity.elderId,
                entity.workerId,
                new Window(entity.serviceDate, entity.startTime, entity.endTime),
                items);
        return new Order(entity.orderId, visit, State.valueOf(entity.status));
    }

    // ---------- /api/m3 只读查询 ----------

    public PageResult<VisitView> listOrders(UserPrincipal current, State status, LocalDate serviceDate,
                                            Source sourceType, int page, int pageSize) {
        QueryWrapper<M3WorkOrderEntity> query = new QueryWrapper<>();
        query.eq(status != null, "status", status == null ? null : status.name())
                .eq(serviceDate != null, "service_date", serviceDate)
                .eq(sourceType != null, "source_type", sourceType == null ? null : sourceType.name());
        if (current.role() == RoleCode.ELDER) {
            query.eq("elder_id", current.userId());
        } else if (current.role() == RoleCode.WORKER) {
            query.eq("worker_id", current.userId());
        }
        query.orderByDesc("service_date").orderByDesc("start_time").orderByAsc("order_id");
        IPage<M3WorkOrderEntity> result = orders.selectPage(new Page<>(page, pageSize), query);
        List<VisitView> items = views.toVisitViews(result.getRecords());
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 订单详情/凭证/历史的可见性：仅参与双方或管理员，其他登录用户返回 13002。 */
    public M3WorkOrderEntity requireVisible(UserPrincipal current, String orderId) {
        M3WorkOrderEntity order = orderId == null ? null : orders.selectById(orderId);
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        boolean admin = current.role() == RoleCode.ADMIN;
        if (!admin && !current.userId().equals(order.elderId) && !current.userId().equals(order.workerId)) {
            throw M3Error.FORBIDDEN_PARTY.exception();
        }
        return order;
    }

    public VisitView visitView(UserPrincipal current, String orderId) {
        return views.toVisitView(requireVisible(current, orderId));
    }

    public RecordView recordView(UserPrincipal current, String orderId) {
        M3WorkOrderEntity order = requireVisible(current, orderId);
        M3FulfillmentRecordEntity record = records.selectByOrderId(orderId);
        M3RatingEntity rating = ratings.selectByOrderId(orderId);
        return views.toRecordView(order, record, rating);
    }

    public List<AuditView> events(UserPrincipal current, String orderId) {
        requireVisible(current, orderId);
        List<M3TransitionEntity> rows = transitions.listByOrderId(orderId);
        return rows.stream().map(views::toAuditView).toList();
    }

    public M3WorkOrderEntity requireByOrderId(String orderId) {
        M3WorkOrderEntity order = orderId == null ? null : orders.selectById(orderId);
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        return order;
    }

    public RecordView recordViewFor(M3WorkOrderEntity order) {
        M3FulfillmentRecordEntity record = records.selectByOrderId(order.orderId);
        M3RatingEntity rating = ratings.selectByOrderId(order.orderId);
        return views.toRecordView(order, record, rating);
    }

    public VisitView visitViewFor(M3WorkOrderEntity order) {
        return views.toVisitView(order);
    }
}