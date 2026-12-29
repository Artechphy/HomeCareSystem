package com.homecare.service.fulfillment;

import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.auth.RoleCode;
import com.homecare.contract.M1PlatformFacade;
import com.homecare.contract.ServiceItemDto;
import com.homecare.contract.visit.ContractFacade;
import com.homecare.contract.visit.ReservationFacade;
import com.homecare.contract.visit.TimeResourceFacade;
import com.homecare.contract.visit.VisitTypes.Item;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Order;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.State;
import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.contract.visit.VisitTypes.Window;
import com.homecare.contract.visit.WorkOrderFacade;
import com.homecare.domain.fulfillment.Ids;
import com.homecare.domain.fulfillment.M3Error;
import com.homecare.domain.fulfillment.PayloadHasher;
import com.homecare.domain.fulfillment.Times;
import com.homecare.entity.fulfillment.M3FulfillmentRecordEntity;
import com.homecare.entity.fulfillment.M3WorkOrderEntity;
import com.homecare.entity.fulfillment.M3WorkOrderServiceEntity;
import com.homecare.mapper.fulfillment.FulfillmentRecordMapper;
import com.homecare.mapper.fulfillment.WorkOrderMapper;
import com.homecare.mapper.fulfillment.WorkOrderServiceMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * M3-01 统一建单、查询与取消：对外实现 WorkOrderFacade。
 * 建单使用来源模块已开启的事务，单条来源核对、双锁、身份/技能/服务快照校验通过后
 * 以幂等键 ON CONFLICT DO NOTHING 写入，并同步初始化履约凭证与首条审计事件。
 */
@Service
public class OrderCommandService implements WorkOrderFacade {
    private final WorkOrderMapper orders;
    private final WorkOrderServiceMapper orderServices;
    private final FulfillmentRecordMapper records;
    private final EventRecorder events;
    private final ReservationFacade reservations;
    private final ContractFacade contracts;
    private final TimeResourceFacade resources;
    private final M1PlatformFacade platform;
    private final Clock clock;

    public OrderCommandService(WorkOrderMapper orders, WorkOrderServiceMapper orderServices,
                               FulfillmentRecordMapper records, EventRecorder events,
                               ReservationFacade reservations, ContractFacade contracts,
                               TimeResourceFacade resources, M1PlatformFacade platform, Clock clock) {
        this.orders = orders;
        this.orderServices = orderServices;
        this.records = records;
        this.events = events;
        this.reservations = reservations;
        this.contracts = contracts;
        this.resources = resources;
        this.platform = platform;
        this.clock = clock;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<Order> createAll(List<Visit> visits) {
        if (visits == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (visits.isEmpty()) {
            return List.of();
        }
        List<Order> created = new ArrayList<>(visits.size());
        for (Visit visit : visits) {
            created.add(createOne(visit));
        }
        return List.copyOf(created);
    }

    private Order createOne(Visit visit) {
        if (visit == null || visit.key() == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        String idempotencyKey = visit.key().idempotencyKey();
        String hash = PayloadHasher.hash(visit);
        M3WorkOrderEntity existing = orders.selectByKey(idempotencyKey);
        if (existing != null) {
            return replay(existing, visit, hash);
        }

        verifySource(visit);
        if (!resources.holds(visit)) {
            throw M3Error.SOURCE_MISMATCH.exception();
        }
        Map<String, ServiceItemDto> catalog = verifyParticipantsAndServices(visit);
        if (visit.key().sourceType() == Source.RESERVATION) {
            M3WorkOrderEntity live = orders.selectLiveReservation(visit.sourceId());
            if (live != null && !live.visitId.equals(visit.key().visitId())) {
                throw M3Error.PAYLOAD_CONFLICT.exception();
            }
        }

        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        M3WorkOrderEntity entity = new M3WorkOrderEntity();
        entity.orderId = Ids.orderId();
        entity.sourceType = visit.key().sourceType().name();
        entity.sourceId = visit.sourceId();
        entity.visitId = visit.key().visitId();
        entity.planId = visit.planId();
        entity.idempotencyKey = idempotencyKey;
        entity.payloadHash = hash;
        entity.status = State.PENDING_VISIT.name();
        entity.failedAttempts = 0;
        entity.createdAt = Times.business(now);
        entity.elderId = visit.elderId();
        entity.workerId = visit.workerId();
        entity.serviceDate = visit.window().serviceDate();
        entity.startTime = visit.window().startTime();
        entity.endTime = visit.window().endTime();

        int inserted;
        try {
            inserted = orders.insertIdempotent(entity);
        } catch (DataIntegrityViolationException conflict) {
            // 仅剩并发下的部分唯一索引冲突；事务已中止，直接转业务冲突，由调用方事务回滚。
            throw M3Error.PAYLOAD_CONFLICT.exception();
        }
        if (inserted == 0) {
            M3WorkOrderEntity replay = orders.selectByKey(idempotencyKey);
            if (replay == null) {
                throw M3Error.PAYLOAD_CONFLICT.exception();
            }
            return replay(replay, visit, hash);
        }

        for (Item item : visit.items()) {
            M3WorkOrderServiceEntity row = new M3WorkOrderServiceEntity();
            row.orderId = entity.orderId;
            row.serviceId = item.serviceId();
            row.minutes = item.minutes();
            row.serviceName = catalog.get(item.serviceId()).name();
            orderServices.insert(row);
        }
        M3FulfillmentRecordEntity record = new M3FulfillmentRecordEntity();
        record.recordId = Ids.recordId();
        record.orderId = entity.orderId;
        records.insert(record);

        events.append(entity.orderId, null, State.PENDING_VISIT.name(), "SYSTEM", "建单", now);
        return new Order(entity.orderId, visit, State.PENDING_VISIT);
    }

    private void verifySource(Visit visit) {
        Optional<Visit> source = switch (visit.key().sourceType()) {
            case RESERVATION -> reservations.assignment(visit.key().visitId());
            case CONTRACT -> contracts.occurrence(visit.key().visitId());
        };
        if (source.isEmpty() || !source.get().equals(visit)) {
            throw M3Error.SOURCE_MISMATCH.exception();
        }
    }

    private Map<String, ServiceItemDto> verifyParticipantsAndServices(Visit visit) {
        Map<String, ServiceItemDto> catalog = new LinkedHashMap<>();
        for (Item item : visit.items()) {
            ServiceItemDto service = platform.findServiceById(item.serviceId())
                    .orElseThrow(M3Error.SOURCE_MISMATCH::exception);
            catalog.put(item.serviceId(), service);
        }
        platform.requireUserWithRole(visit.elderId(), RoleCode.ELDER);
        platform.requireUserWithRole(visit.workerId(), RoleCode.WORKER);
        Set<String> skills = new HashSet<>(platform.listWorkerSkillIds(visit.workerId()));
        if (!skills.containsAll(catalog.keySet())) {
            throw M3Error.SOURCE_MISMATCH.exception();
        }
        return catalog;
    }

    private Order replay(M3WorkOrderEntity existing, Visit visit, String hash) {
        if (!existing.payloadHash.trim().equals(hash)) {
            throw M3Error.PAYLOAD_CONFLICT.exception();
        }
        return new Order(existing.orderId, visit, State.valueOf(existing.status));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Order> find(Key key) {
        if (key == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(orders.selectBySourceVisit(key.sourceType().name(), key.visitId()))
                .map(this::toOrder);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Order> byOrderId(String orderId) {
        if (orderId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(orders.selectById(orderId)).map(this::toOrder);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Key key, String reason) {
        if (key == null || reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        M3WorkOrderEntity order = orders.lockBySourceVisit(key.sourceType().name(), key.visitId());
        if (order == null) {
            throw M3Error.ORDER_NOT_FOUND.exception();
        }
        if (State.CANCELLED.name().equals(order.status)) {
            return;
        }
        if (!State.PENDING_VISIT.name().equals(order.status)) {
            throw M3Error.ILLEGAL_TRANSITION.exception();
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        orders.updateStatus(order.orderId, State.CANCELLED.name());
        events.append(order.orderId, order.status, State.CANCELLED.name(), "SYSTEM",
                "来源方撤销：" + reason.trim(), now);
    }

    private Order toOrder(M3WorkOrderEntity entity) {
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
}