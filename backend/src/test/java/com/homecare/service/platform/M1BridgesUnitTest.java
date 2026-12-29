package com.homecare.service.platform;

import com.homecare.auth.AuthContext;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.auth.UserStatus;
import com.homecare.common.api.BusinessException;
import com.homecare.contract.SettlementRecordDto;
import com.homecare.contract.SettlementRecordDto.SettlementStatus;
import com.homecare.contract.SettlementRecordDto.SettlementType;
import com.homecare.contract.UserSummaryDto;
import com.homecare.contract.visit.SettlementQueryProvider;
import com.homecare.contract.visit.VisitTypes.*;
import com.homecare.contract.visit.WorkOrderFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class M1BridgesUnitTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final LocalDate TODAY = LocalDate.of(2027, 2, 8);
    private static final Clock FIXED_CLOCK = Clock.fixed(TODAY.atTime(9, 0).atZone(SHANGHAI).toInstant(), SHANGHAI);

    @AfterEach
    void clearAuth() {
        AuthContext.clear();
    }

    @Test
    void settlementAggregationRequiresBothTracksAndPreservesSameIdAcrossTracks() {
        UserDirectory stubUsers = new StubUserDirectory(
                new UserSummaryDto("U-ELDER-01", RoleCode.ELDER, "老人甲", UserStatus.ACTIVE),
                new Contact("138-0010-2041", "幸福路 18 号"));

        OffsetDateTime t1 = OffsetDateTime.parse("2027-02-01T10:00:00+08:00");
        OffsetDateTime t2 = OffsetDateTime.parse("2027-02-02T10:00:00+08:00");

        SettlementRecordDto once = new SettlementRecordDto("B-SHARED", SettlementType.ONCE_ORDER, "O1",
                "U-ELDER-01", "U-WORKER-01", "2027-02-01 按次", new BigDecimal("86.67"), SettlementStatus.RECORDED, t1);
        SettlementRecordDto leaked = new SettlementRecordDto("B-LEAK", SettlementType.ONCE_ORDER, "O2",
                "U-ELDER-02", "U-WORKER-01", "2027-02-01 按次", new BigDecimal("50.00"), SettlementStatus.RECORDED, t1);
        SettlementRecordDto contract = new SettlementRecordDto("B-SHARED", SettlementType.CONTRACT_PERIOD, "C1",
                "U-ELDER-01", "U-WORKER-01", "2027-01 合同月薪", new BigDecimal("2800.00"), SettlementStatus.ADJUSTED, t2);

        SettlementQueryProvider m2 = provider(SettlementType.ONCE_ORDER, List.of(once, leaked));
        SettlementQueryProvider m4 = provider(SettlementType.CONTRACT_PERIOD, List.of(contract));

        // 缺轨返回 503 / 10500
        SettlementReadService missingTrack = new SettlementReadService(List.of(m2), stubUsers);
        assertThatThrownBy(() -> missingTrack.query(new UserPrincipal("U-ELDER-01", RoleCode.ELDER, UserStatus.ACTIVE), null, 1, 20))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.code()).isEqualTo(10500);
                    assertThat(be.status().value()).isEqualTo(503);
                });

        // 重复轨返回 503 / 10500
        SettlementReadService duplicateTrack = new SettlementReadService(List.of(m2, m2, m4), stubUsers);
        assertThatThrownBy(() -> duplicateTrack.query(new UserPrincipal("U-ELDER-01", RoleCode.ELDER, UserStatus.ACTIVE), null, 1, 20))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).status().value()).isEqualTo(503));

        // 两轨齐全：过滤越权泄漏，保留跨轨同 ID，按 createdAt 降序稳定分页
        SettlementReadService ok = new SettlementReadService(List.of(m2, m4), stubUsers);
        var page = ok.query(new UserPrincipal("U-ELDER-01", RoleCode.ELDER, UserStatus.ACTIVE), null, 1, 20);
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting(SettlementRecordDto::settlementType)
                .containsExactly(SettlementType.CONTRACT_PERIOD, SettlementType.ONCE_ORDER);
        assertThat(page.items()).extracting(SettlementRecordDto::settlementId)
                .containsExactly("B-SHARED", "B-SHARED");

        // 状态过滤（ADJUSTED）
        var adjustedOnly = ok.query(new UserPrincipal("U-ELDER-01", RoleCode.ELDER, UserStatus.ACTIVE),
                SettlementStatus.ADJUSTED, 1, 20);
        assertThat(adjustedOnly.total()).isEqualTo(1);
        assertThat(adjustedOnly.items().get(0).settlementType()).isEqualTo(SettlementType.CONTRACT_PERIOD);
    }

    @Test
    void visitContactEnforcesWorkerDayStatusAndCompleteness() {
        Visit todayVisit = new Visit(new Key(Source.RESERVATION, "A1"), "R1", null,
                "U-ELDER-01", "U-WORKER-01", new Window(TODAY, LocalTime.of(9, 0), LocalTime.of(11, 0)),
                List.of(new Item("SVC-01", 120)));
        Visit tomorrowVisit = new Visit(new Key(Source.RESERVATION, "A2"), "R2", null,
                "U-ELDER-01", "U-WORKER-01", new Window(TODAY.plusDays(1), LocalTime.of(9, 0), LocalTime.of(11, 0)),
                List.of(new Item("SVC-01", 120)));

        WorkOrderFacade orders = new WorkOrderFacade() {
            @Override public Order create(Visit visit) { throw new UnsupportedOperationException(); }
            @Override public List<Order> createAll(List<Visit> visits) { throw new UnsupportedOperationException(); }
            @Override public Optional<Order> find(Key key) { return Optional.empty(); }
            @Override public void cancel(Key key, String reason) { throw new UnsupportedOperationException(); }
            @Override public Optional<Order> byOrderId(String orderId) {
                return switch (orderId) {
                    case "O-TODAY" -> Optional.of(new Order("O-TODAY", todayVisit, State.PENDING_VISIT));
                    case "O-DONE" -> Optional.of(new Order("O-DONE", todayVisit, State.PENDING_CONFIRM));
                    case "O-TOMORROW" -> Optional.of(new Order("O-TOMORROW", tomorrowVisit, State.PENDING_VISIT));
                    default -> Optional.empty();
                };
            }
        };

        UserDirectory completeUsers = new StubUserDirectory(
                new UserSummaryDto("U-ELDER-01", RoleCode.ELDER, "老人甲", UserStatus.ACTIVE),
                new Contact("138-0010-2041", "幸福路 18 号"));
        VisitContactService service = new VisitContactService(singletonProvider(orders), completeUsers,
                singletonProvider(FIXED_CLOCK));

        // 正常：当天指派 ACTIVE 劳务 + PENDING_VISIT
        UserPrincipal w1 = new UserPrincipal("U-WORKER-01", RoleCode.WORKER, UserStatus.ACTIVE);
        UserPrincipal w2 = new UserPrincipal("U-WORKER-02", RoleCode.WORKER, UserStatus.ACTIVE);
        UserPrincipal w1Paused = new UserPrincipal("U-WORKER-01", RoleCode.WORKER, UserStatus.PAUSED);

        Contact contact = service.requireForWorker(w1, "O-TODAY");
        assertThat(contact.phone()).isEqualTo("138-0010-2041");
        assertThat(contact.address()).isEqualTo("幸福路 18 号");

        // 非当天拒绝
        assertThatThrownBy(() -> service.requireForWorker(w1, "O-TOMORROW"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).code()).isEqualTo(10003));

        // 已签退拒绝
        assertThatThrownBy(() -> service.requireForWorker(w1, "O-DONE"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).code()).isEqualTo(10003));

        // 非本人劳务拒绝
        assertThatThrownBy(() -> service.requireForWorker(w2, "O-TODAY"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).code()).isEqualTo(10003));

        // 暂停劳务拒绝 10005
        assertThatThrownBy(() -> service.requireForWorker(w1Paused, "O-TODAY"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).code()).isEqualTo(10005));

        // 缺失住址返回 409 / 11009
        UserDirectory missingAddress = new StubUserDirectory(
                new UserSummaryDto("U-ELDER-01", RoleCode.ELDER, "老人甲", UserStatus.ACTIVE),
                new Contact("138-0010-2041", ""));
        VisitContactService incompleteService = new VisitContactService(singletonProvider(orders), missingAddress,
                singletonProvider(FIXED_CLOCK));
        assertThatThrownBy(() -> incompleteService.requireForWorker(w1, "O-TODAY"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.code()).isEqualTo(11009);
                    assertThat(be.status().value()).isEqualTo(409);
                });
    }

    private static SettlementQueryProvider provider(SettlementType type, List<SettlementRecordDto> rows) {
        return new SettlementQueryProvider() {
            @Override public SettlementType type() { return type; }
            @Override public List<SettlementRecordDto> visibleTo(UserSummaryDto principal) { return rows; }
        };
    }

    private static <T> ObjectProvider<T> singletonProvider(T value) {
        return new ObjectProvider<>() {
            @Override public T getObject(Object... args) { return value; }
            @Override public T getIfAvailable() { return value; }
            @Override public T getIfUnique() { return value; }
            @Override public T getObject() { return value; }
        };
    }

    private static final class StubUserDirectory extends UserDirectory {
        private final UserSummaryDto summary;
        private final Contact contact;

        StubUserDirectory(UserSummaryDto summary, Contact contact) {
            super(null, null, null, null);
            this.summary = summary;
            this.contact = contact;
        }

        @Override UserSummaryDto requireSummary(String userId) { return summary; }
        @Override Contact readElderContact(String elderId) { return contact; }
    }
}
