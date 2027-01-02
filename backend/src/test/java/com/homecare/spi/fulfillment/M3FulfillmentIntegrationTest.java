package com.homecare.spi.fulfillment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.homecare.HomeCareApplication;
import com.homecare.common.api.BusinessException;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.auth.UserStatus;
import com.homecare.contract.visit.ContractFacade;
import com.homecare.contract.visit.FulfillmentFacade;
import com.homecare.contract.visit.ReservationFacade;
import com.homecare.contract.visit.TimeResourceFacade;
import com.homecare.contract.visit.VisitTypes;
import com.homecare.contract.visit.VisitTypes.Conflict;
import com.homecare.contract.visit.VisitTypes.ContractSummary;
import com.homecare.contract.visit.VisitTypes.Evidence;
import com.homecare.contract.visit.VisitTypes.History;
import com.homecare.contract.visit.VisitTypes.Item;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Order;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.State;
import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.contract.visit.VisitTypes.Window;
import com.homecare.contract.visit.WorkOrderFacade;
import com.homecare.domain.fulfillment.PayloadHasher;
import com.homecare.service.fulfillment.ExceptionService;
import com.homecare.service.fulfillment.FulfillmentService;
import com.homecare.controller.fulfillment.PassView;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M3 履约模块集成测试（M3-T01 ~ M3-T11）。
 * 真实 PostgreSQL 16 隔离 schema（导入 M1 与 M3 建表/种子脚本）+ MockMvc + 可控 Clock；
 * M2/M4 的上游接口在测试内以内存替身注入，真实模块就绪后自动让位。
 */
@SpringBootTest(classes = {HomeCareApplication.class, M3FulfillmentIntegrationTest.StubConfig.class})
@AutoConfigureMockMvc
@DirtiesContext
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class M3FulfillmentIntegrationTest {
    private static final String PASSWORD = "HomeCare@2026";
    private static final String ELDER = "U-ELDER-01";
    private static final String ELDER_2 = "U-ELDER-02";
    private static final String WORKER = "U-WORKER-01";
    private static final String WORKER_2 = "U-WORKER-02";
    private static final String WORKER_3 = "U-WORKER-03";
    private static final String ADMIN = "U-ADMIN-01";
    private static final String API = "/api/m3";
    private static final ZoneOffset OFFSET = ZoneOffset.ofHours(8);

    /** 测试替身登记的来源与时间锁。 */
    static final Map<String, Visit> ASSIGNMENTS = new ConcurrentHashMap<>();
    static final Map<String, Visit> OCCURRENCES = new ConcurrentHashMap<>();
    static final Set<String> LOCKS = ConcurrentHashMap.newKeySet();
    static final MutableClock CLOCK = new MutableClock();

    private static Pg16Fixture fixture;

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkOrderFacade workOrders;
    @Autowired private FulfillmentFacade fulfillmentFacade;
    @Autowired private FulfillmentService fulfillmentService;
    @Autowired private ExceptionService exceptionService;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        if (fixture == null) {
            fixture = Pg16Fixture.create();
        }
        registry.add("spring.datasource.url", fixture::schemaUrl);
        registry.add("spring.datasource.username", fixture::username);
        registry.add("spring.datasource.password", fixture::password);
        registry.add("homecare.m3.code-secret", () -> "m3-integration-test-secret-0123456789");
    }

    @AfterAll
    static void cleanDatabase() throws SQLException {
        if (fixture != null) {
            fixture.dropSchema();
        }
    }

    @BeforeEach
    void resetStubs() {
        ASSIGNMENTS.clear();
        OCCURRENCES.clear();
        LOCKS.clear();
    }

    // ------------------------------------------------------------------ M3-T01

    @Test
    @org.junit.jupiter.api.Order(1)
    void t01_createAllWritesUnifiedOrderSnapshotsAndAudit() throws Exception {
        LocalDate day = LocalDate.of(2027, 2, 1);
        clock(day, "08:00:00");
        Visit reservation = register(reservation("A-T01", "R-T01", day, "09:00", "11:00", ELDER, WORKER, items()));
        Visit contract = register(contract("V-T01", "C-T01", "P-T01", day, "09:00", "11:00", ELDER, WORKER, items()));

        List<Order> created = workOrders.createAll(List.of(reservation, contract));
        assertThat(created).hasSize(2).allMatch(order -> order.status() == State.PENDING_VISIT);
        String reservationOrderId = created.get(0).orderId();
        String contractOrderId = created.get(1).orderId();
        assertThat(reservationOrderId).isNotEqualTo(contractOrderId).isNotIn("O1", "O2", "O3", "O4", "O5");

        assertThat(count("SELECT count(*) FROM m3_work_order WHERE visit_id = ?", "A-T01")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM m3_work_order WHERE visit_id = ?", "V-T01")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM m3_work_order_service WHERE order_id = ?", contractOrderId)).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT service_id, minutes, service_name FROM m3_work_order_service "
                + "WHERE order_id = ? ORDER BY service_id", contractOrderId))
                .extracting(row -> row.get("service_id") + "/" + row.get("minutes") + "/" + row.get("service_name"))
                .containsExactly("SVC-01/80/居家日常保洁", "SVC-02/40/衣物清洗与晾晒收纳");
        assertThat(count("SELECT count(*) FROM m3_fulfillment_record WHERE order_id = ? AND checkin_at IS NULL "
                + "AND checkout_at IS NULL AND summary IS NULL", contractOrderId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM m3_transition WHERE order_id = ? AND from_status IS NULL "
                + "AND to_status = 'PENDING_VISIT' AND actor_id = 'SYSTEM'", contractOrderId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT payload_hash FROM m3_work_order WHERE order_id = ?", String.class, contractOrderId))
                .isEqualTo(PayloadHasher.hash(contract));

        // 统一工单查询与接口字段（OpenAPI Visit）
        assertThat(workOrders.find(new Key(Source.RESERVATION, "A-T01"))).isPresent()
                .get().satisfies(order -> {
                    assertThat(order.orderId()).isEqualTo(reservationOrderId);
                    assertThat(order.visit()).isEqualTo(reservation);
                });
        assertThat(workOrders.byOrderId(contractOrderId)).isPresent()
                .get().satisfies(order -> assertThat(order.visit().planId()).isEqualTo("P-T01"));

        String elder = token(ELDER);
        call(get(API + "/orders/" + contractOrderId), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(contractOrderId))
                .andExpect(jsonPath("$.data.sourceType").value("CONTRACT"))
                .andExpect(jsonPath("$.data.sourceId").value("C-T01"))
                .andExpect(jsonPath("$.data.visitId").value("V-T01"))
                .andExpect(jsonPath("$.data.planId").value("P-T01"))
                .andExpect(jsonPath("$.data.status").value("PENDING_VISIT"))
                .andExpect(jsonPath("$.data.elderId").value(ELDER))
                .andExpect(jsonPath("$.data.workerId").value(WORKER))
                .andExpect(jsonPath("$.data.serviceDate").value("2027-02-01"))
                .andExpect(jsonPath("$.data.startTime").value("09:00"))
                .andExpect(jsonPath("$.data.endTime").value("11:00"))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].serviceId").value("SVC-01"))
                .andExpect(jsonPath("$.data.items[0].serviceName").value("居家日常保洁"));

        call(get(API + "/orders/" + reservationOrderId), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sourceType").value("RESERVATION"))
                .andExpect(jsonPath("$.data.planId").doesNotExist());

        call(get(API + "/orders").param("serviceDate", "2027-02-01"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[*].visitId", hasItem("A-T01")))
                .andExpect(jsonPath("$.data.items[*].visitId", hasItem("V-T01")))
                .andExpect(jsonPath("$.data.items[*].orderId", hasItem(reservationOrderId)));

        // 模块自动发现
        mvc.perform(get("/api/common/modules")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id=='m3_fulfillment')].mode", contains("LIVE")))
                .andExpect(jsonPath("$.data[?(@.id=='m3_fulfillment')].apiPrefix", contains("/api/m3")));

        // 规范载荷摘要与数据库种子一致
        Visit seedO1 = new Visit(new Key(Source.RESERVATION, "A1"), "R1", null, ELDER, WORKER,
                new Window(LocalDate.of(2026, 12, 7), LocalTime.of(9, 0), LocalTime.of(11, 0)),
                List.of(new Item("SVC-01", 80), new Item("SVC-02", 40)));
        assertThat(PayloadHasher.hash(seedO1))
                .isEqualTo("58e601ffbc3fada0f087d6b1e872f829a3c8a0e293b4db4bec68f75afbfab4e9");
    }

    // ------------------------------------------------------------------ M3-T02

    @Test
    @org.junit.jupiter.api.Order(2)
    void t02_idempotentReplayAndContentConflictRollsBackWholeBatch() throws Exception {
        LocalDate day = LocalDate.of(2027, 2, 2);
        clock(day, "08:00:00");
        Visit original = register(reservation("A-T02", "R-T02", day, "09:00", "11:00", ELDER, WORKER, items()));
        Order first = workOrders.create(original);

        Order replay = workOrders.createAll(List.of(original)).getFirst();
        assertThat(replay.orderId()).isEqualTo(first.orderId());
        assertThat(replay.status()).isEqualTo(State.PENDING_VISIT);
        assertThat(count("SELECT count(*) FROM m3_work_order WHERE visit_id = ?", "A-T02")).isEqualTo(1);

        Visit changed = new Visit(original.key(), original.sourceId(), original.planId(), original.elderId(),
                original.workerId(), new Window(day.plusDays(1), LocalTime.of(9, 0), LocalTime.of(11, 0)), items());
        assertThatThrownBy(() -> workOrders.createAll(List.of(changed)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.code()).isEqualTo(13009);
                    assertThat(error.status().value()).isEqualTo(409);
                });

        // 新单 + 冲突单同批：整批回滚，新单不落库
        Visit fresh = register(reservation("A-T02-B", "R-T02-B", day, "09:00", "11:00", ELDER, WORKER, items()));
        assertThatThrownBy(() -> workOrders.createAll(List.of(fresh, changed)))
                .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.code()).isEqualTo(13009));
        assertThat(count("SELECT count(*) FROM m3_work_order WHERE visit_id = ?", "A-T02-B")).isZero();
        assertThat(count("SELECT count(*) FROM m3_fulfillment_record WHERE order_id = ?", first.orderId())).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM m3_transition WHERE order_id = ?", first.orderId())).isEqualTo(1);
    }

    // ------------------------------------------------------------------ M3-T03

    @Test
    @org.junit.jupiter.api.Order(3)
    void t03_forgedSourceOrMissingLockRejectedWithoutResidue() throws Exception {
        LocalDate day = LocalDate.of(2027, 2, 3);
        clock(day, "08:00:00");

        // 来源查无记录
        Visit missing = reservation("A-T03-MISSING", "R-T03-MISSING", day, "09:00", "11:00", ELDER, WORKER, items());
        LOCKS.add(missing.key().idempotencyKey());
        expectCode(() -> workOrders.create(missing), 13005);

        // 来源返回内容与入参不一致
        Visit requested = reservation("A-T03-DIFF", "R-T03-DIFF", day, "09:00", "11:00", ELDER, WORKER, items());
        Visit stored = new Visit(requested.key(), requested.sourceId(), null, ELDER, WORKER_2,
                requested.window(), items());
        ASSIGNMENTS.put("A-T03-DIFF", stored);
        LOCKS.add(requested.key().idempotencyKey());
        expectCode(() -> workOrders.create(requested), 13005);

        // 来源一致但时间锁未持有
        Visit unlocked = reservation("A-T03-LOCK", "R-T03-LOCK", day, "09:00", "11:00", ELDER, WORKER, items());
        ASSIGNMENTS.put("A-T03-LOCK", unlocked);
        expectCode(() -> workOrders.create(unlocked), 13005);

        // 劳务不具备上门内容所需技能
        Visit unskilled = register(contract("V-T03-SKILL", "C-T03", "P-T03", day, "09:00", "11:00", ELDER, WORKER,
                List.of(new Item("SVC-04", 120))));
        expectCode(() -> workOrders.create(unskilled), 13005);

        assertThat(count("SELECT count(*) FROM m3_work_order WHERE visit_id LIKE ?", "%-T03-%")).isZero();
        assertThat(count("SELECT count(*) FROM m3_work_order_service WHERE order_id IN "
                + "(SELECT order_id FROM m3_work_order WHERE visit_id LIKE ?)", "%-T03-%")).isZero();
    }

    // ------------------------------------------------------------------ M3-T04

    @Test
    @org.junit.jupiter.api.Order(4)
    void t04_nonParticipantAndRoleBoundariesRejected() throws Exception {
        LocalDate day = LocalDate.of(2027, 2, 4);
        clock(day, "08:50:00");
        Order order = workOrders.create(register(reservation("A-T04", "R-T04", day, "09:00", "11:00", ELDER, WORKER, items())));
        String orderId = order.orderId();
        String elder = token(ELDER);
        String elder2 = token(ELDER_2);
        String worker = token(WORKER);
        String worker2 = token(WORKER_2);
        String admin = token(ADMIN);

        // 其他劳务签到 / 其他老人取码：403 + 13002，响应不含服务码
        expectError(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", "123456")), worker2, 403, 13002);
        ResultActions otherElderCode = call(post(API + "/orders/" + orderId + "/code"), elder2)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(13002))
                .andExpect(jsonPath("$.data").doesNotExist());
        assertThat(otherElderCode.andReturn().getResponse().getContentAsString()).doesNotContain("expiresAt");

        // 角色边界
        expectError(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", "123456")), elder, 403, 10003);
        expectError(post(API + "/orders/" + orderId + "/code"), worker, 403, 10003);
        expectError(get(API + "/orders/" + orderId), worker2, 403, 13002);
        expectError(get(API + "/orders/" + orderId + "/record"), elder2, 403, 13002);
        expectError(get(API + "/orders/" + orderId + "/events"), worker2, 403, 13002);
        expectError(get(API + "/orders/" + orderId), null, 401, 10002);

        // 非参与方列表不可见，管理员可读
        call(get(API + "/orders").param("serviceDate", "2027-02-04"), worker2).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        call(get(API + "/orders/" + orderId), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(orderId));
        call(get(API + "/orders/" + orderId), worker).andExpect(status().isOk());

        // 清理：撤销待上门工单，避免影响后续缺勤扫描用例的计数假设
        workOrders.cancel(order.visit().key(), "用例清理");
    }

    // ------------------------------------------------------------------ M3-T05

    @Test
    @org.junit.jupiter.api.Order(5)
    void t05_serviceCodeIssueRefreshWrongAttemptsAndExpiry() throws Exception {
        LocalDate day = LocalDate.of(2027, 2, 5);
        String elder = token(ELDER);
        String worker = token(WORKER);

        // 过早取码：窗口前 15 分钟之外拒绝
        clock(day, "08:44:59");
        String orderId = workOrders.create(register(reservation("A-T05", "R-T05", day, "09:00", "11:00", ELDER, WORKER, items()))).orderId();
        expectError(post(API + "/orders/" + orderId + "/code"), elder, 409, 13006);

        // [08:45, 11:00) 可签发，有效期 10 分钟
        clock(day, "08:45:00");
        String issued = issueCode(orderId, elder);
        assertThat(issued).matches("[0-9]{6}");
        call(post(API + "/orders/" + orderId + "/code"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expiresAt").value("2027-02-05T08:55:00+08:00"));

        // 过早签到（窗口前）先于核码检查 → 13006，且不增加失败计数
        clock(day, "08:45:30");
        expectError(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", issued)), worker, 409, 13006);
        assertThat(count("SELECT failed_attempts FROM m3_work_order WHERE order_id = ?", orderId)).isZero();

        // 刷新：旧码作废、新码有效，失败计数重置
        clock(day, "08:55:00");
        String refreshed = issued;
        for (int i = 0; i < 6 && refreshed.equals(issued); i++) {
            refreshed = issueCode(orderId, elder);
        }
        assertThat(refreshed).isNotEqualTo(issued);

        // 错码 → 13004，失败计数独立提交（先落库再返回错误）
        clock(day, "09:00:30");
        String wrong = "000000".equals(refreshed) ? "111111" : "000000";
        expectError(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", wrong)), worker, 400, 13004);
        assertThat(count("SELECT failed_attempts FROM m3_work_order WHERE order_id = ?", orderId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM m3_transition WHERE order_id = ?", orderId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM m3_work_order WHERE order_id = ?", String.class, orderId))
                .isEqualTo("PENDING_VISIT");

        // 再次刷新后旧码作废、新码有效
        clock(day, "09:01:00");
        String fresh = refreshed;
        for (int i = 0; i < 6 && fresh.equals(refreshed); i++) {
            fresh = issueCode(orderId, elder);
        }
        assertThat(fresh).isNotEqualTo(refreshed);
        assertThat(count("SELECT failed_attempts FROM m3_work_order WHERE order_id = ?", orderId)).isZero();
        expectError(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", refreshed)), worker, 400, 13004);
        call(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", fresh)), worker)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_SERVICE"));
        assertThat(jdbc.queryForObject("SELECT code_digest FROM m3_work_order WHERE order_id = ?", String.class, orderId))
                .isNull();
        assertThat(jdbc.queryForMap("SELECT checkin_at, actual_minutes FROM m3_fulfillment_record WHERE order_id = ?", orderId))
                .containsEntry("actual_minutes", null);

        // 重复签到
        expectError(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", fresh)), worker, 409, 13003);

        // 错误 5 次失效
        clock(day, "09:02:00");
        String limitedId = workOrders.create(register(reservation("A-T05-LIMIT", "R-T05-LIMIT", day, "09:00", "11:00", ELDER, WORKER, items()))).orderId();
        String limitedCode = issueCode(limitedId, elder);
        String badCode = "000000".equals(limitedCode) ? "111111" : "000000";
        for (int attempt = 1; attempt <= 5; attempt++) {
            expectError(withBody(post(API + "/orders/" + limitedId + "/check-in"), Map.of("code", badCode)), worker, 400, 13004);
            assertThat(count("SELECT failed_attempts FROM m3_work_order WHERE order_id = ?", limitedId)).isEqualTo(attempt);
        }
        assertThat(jdbc.queryForObject("SELECT code_digest FROM m3_work_order WHERE order_id = ?", String.class, limitedId)).isNull();
        expectError(withBody(post(API + "/orders/" + limitedId + "/check-in"), Map.of("code", limitedCode)), worker, 400, 13004);
        clock(day, "09:03:00");
        String reissued = issueCode(limitedId, elder);
        assertThat(count("SELECT failed_attempts FROM m3_work_order WHERE order_id = ?", limitedId)).isZero();
        call(withBody(post(API + "/orders/" + limitedId + "/check-in"), Map.of("code", reissued)), worker)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("IN_SERVICE"));

        // 过期码（10 分钟内未使用，截止不晚于窗口结束）
        clock(day, "09:04:00");
        Order expiring = workOrders.create(register(reservation("A-T05-EXP", "R-T05-EXP", day, "09:00", "11:00", ELDER, WORKER, items())));
        String expiringCode = issueCode(expiring.orderId(), elder);
        clock(day, "09:14:01");
        expectError(withBody(post(API + "/orders/" + expiring.orderId() + "/check-in"), Map.of("code", expiringCode)), worker, 400, 13004);
        workOrders.cancel(expiring.visit().key(), "用例清理");
    }

    // ------------------------------------------------------------------ M3-T06

    @Test
    @org.junit.jupiter.api.Order(6)
    void t06_earlyCheckoutOrBlankSummaryRejectedWithoutAuditGrowth() throws Exception {
        LocalDate day = LocalDate.of(2027, 2, 6);
        clock(day, "09:00:00");
        Order order = workOrders.create(register(reservation("A-T06", "R-T06", day, "09:00", "11:00", ELDER, WORKER, items())));
        String orderId = order.orderId();
        String elder = token(ELDER);
        String worker = token(WORKER);
        String code = issueCode(orderId, elder);
        call(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", code)), worker)
                .andExpect(status().isOk());

        clock(day, "10:59:00");
        expectError(withBody(post(API + "/orders/" + orderId + "/check-out"), Map.of("summary", "完成保洁")), worker, 409, 13006);
        call(get(API + "/orders/" + orderId + "/events"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        clock(day, "11:00:00");
        expectError(withBody(post(API + "/orders/" + orderId + "/check-out"), Map.of("summary", "   ")), worker, 400, 10001);
        call(get(API + "/orders/" + orderId + "/events"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
        assertThat(jdbc.queryForObject("SELECT checkout_at FROM m3_fulfillment_record WHERE order_id = ?", Object.class, orderId))
                .isNull();

        call(withBody(post(API + "/orders/" + orderId + "/check-out"), Map.of("summary", "  完成保洁与洗护  ")), worker)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING_CONFIRM"));
        call(get(API + "/orders/" + orderId + "/record"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.actualMinutes").value(120))
                .andExpect(jsonPath("$.data.summary").value("完成保洁与洗护"))
                .andExpect(jsonPath("$.data.checkinAt").value("2027-02-06T09:00:00+08:00"))
                .andExpect(jsonPath("$.data.checkoutAt").value("2027-02-06T11:00:00+08:00"))
                .andExpect(jsonPath("$.data.confirmedAt").doesNotExist());
        call(get(API + "/orders/" + orderId + "/events"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[2].fromStatus").value("IN_SERVICE"))
                .andExpect(jsonPath("$.data[2].toStatus").value("PENDING_CONFIRM"));

        // 重复签退
        expectError(withBody(post(API + "/orders/" + orderId + "/check-out"), Map.of("summary", "再次签退")), worker, 409, 13003);
        call(get(API + "/orders/" + orderId + "/events"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3));
    }

    // ------------------------------------------------------------------ M3-T07

    @Test
    @org.junit.jupiter.api.Order(7)
    void t07_lateAndOvertimeRecordedAsFactsThenException() throws Exception {
        LocalDate day = LocalDate.of(2027, 2, 7);
        String elder = token(ELDER);
        String worker = token(WORKER);

        // 宽限期内（约定结束 5 分钟内）准点签到+签退正常转 PENDING_CONFIRM（不误报 OVERTIME）
        clock(day, "09:00:00");
        Order graceOrder = workOrders.create(register(reservation("A-T07-G", "R-T07-G", day, "09:00", "11:00", ELDER, WORKER, items())));
        String graceCode = issueCode(graceOrder.orderId(), elder);
        call(withBody(post(API + "/orders/" + graceOrder.orderId() + "/check-in"), Map.of("code", graceCode)), worker).andExpect(status().isOk());
        clock(day, "11:05:00");
        call(withBody(post(API + "/orders/" + graceOrder.orderId() + "/check-out"), Map.of("summary", "宽限期内填写完成说明签退")), worker)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING_CONFIRM"));
        call(get(API + "/orders/" + graceOrder.orderId() + "/record"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.actualMinutes").value(125));

        // 迟到 1 分钟 + 超出 15 分钟宽限（晚 20 分钟）：实耗 139 分，主类 OVERTIME，理由列出两项偏差
        clock(day, "09:01:00");
        Order order = workOrders.create(register(reservation("A-T07", "R-T07", day, "09:00", "11:00", ELDER, WORKER, items())));
        String orderId = order.orderId();
        String code = issueCode(orderId, elder);
        call(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", code)), worker).andExpect(status().isOk());
        clock(day, "11:20:00");
        call(withBody(post(API + "/orders/" + orderId + "/check-out"), Map.of("summary", "完成全部内容")), worker)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("EXCEPTION"));
        call(get(API + "/orders/" + orderId + "/record"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.actualMinutes").value(139))
                .andExpect(jsonPath("$.data.checkinAt").value("2027-02-07T09:01:00+08:00"))
                .andExpect(jsonPath("$.data.checkoutAt").value("2027-02-07T11:20:00+08:00"));
        call(get(API + "/exceptions").param("orderId", orderId), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].kind").value("OVERTIME"))
                .andExpect(jsonPath("$.data.items[0].reportedBy").value("SYSTEM"))
                .andExpect(jsonPath("$.data.items[0].decision").doesNotExist());
        String reason = jdbc.queryForObject("SELECT reason FROM m3_exception WHERE order_id = ?", String.class, orderId);
        assertThat(reason).contains("签到晚于约定开始 1 分钟").contains("签退晚于约定结束 20 分钟");
        call(get(API + "/orders/" + orderId + "/events"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[2].fromStatus").value("IN_SERVICE"))
                .andExpect(jsonPath("$.data[2].toStatus").value("EXCEPTION"));

        Evidence evidence = fulfillmentFacade.evidence(order.visit().key()).orElseThrow();
        assertThat(evidence.order().status()).isEqualTo(State.EXCEPTION);
        assertThat(evidence.checkinAt()).isEqualTo(at(day, "09:01:00"));
        assertThat(evidence.checkoutAt()).isEqualTo(at(day, "11:20:00"));
        assertThat(evidence.exceptionKinds()).containsExactly("OVERTIME");
        assertThat(evidence.rating()).isNull();

        // 仅迟到：主类 LATE
        clock(day, "09:02:00");
        Order lateOnly = workOrders.create(register(reservation("A-T07-B", "R-T07-B", day, "09:00", "11:00", ELDER, WORKER, items())));
        String lateCode = issueCode(lateOnly.orderId(), elder);
        call(withBody(post(API + "/orders/" + lateOnly.orderId() + "/check-in"), Map.of("code", lateCode)), worker).andExpect(status().isOk());
        clock(day, "11:00:00");
        call(withBody(post(API + "/orders/" + lateOnly.orderId() + "/check-out"), Map.of("summary", "准时完成")), worker)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("EXCEPTION"));
        call(get(API + "/exceptions").param("orderId", lateOnly.orderId()), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].kind").value("LATE"));
        assertThat(jdbc.queryForObject("SELECT reason FROM m3_exception WHERE order_id = ?", String.class, lateOnly.orderId()))
                .isEqualTo("签到晚于约定开始 2 分钟");
    }

    // ------------------------------------------------------------------ M3-T08

    @Test
    @org.junit.jupiter.api.Order(8)
    void t08_disputeResolvedToConfirmThenElderConfirmsAndRatesOnce() throws Exception {
        LocalDate day = LocalDate.of(2027, 2, 8);
        String elder = token(ELDER);
        String worker = token(WORKER);
        String admin = token(ADMIN);

        clock(day, "09:00:00");
        Order order = workOrders.create(register(reservation("A-T08", "R-T08", day, "09:00", "11:00", ELDER, WORKER, items())));
        String orderId = order.orderId();
        String code = issueCode(orderId, elder);
        call(withBody(post(API + "/orders/" + orderId + "/check-in"), Map.of("code", code)), worker).andExpect(status().isOk());
        clock(day, "11:00:00");
        call(withBody(post(API + "/orders/" + orderId + "/check-out"), Map.of("summary", "完成保洁")), worker).andExpect(status().isOk());

        // 评价尚未确认的工单被拒绝
        clock(day, "11:01:00");
        expectError(withBody(post(API + "/orders/" + orderId + "/rating"), Map.of("rating", 5)), elder, 409, 13007);

        // 老人登记异议 → EXCEPTION，未决期间禁止再登记
        call(withBody(post(API + "/orders/" + orderId + "/exceptions"), Map.of("kind", "DISPUTE", "reason", "厨房台面未清理")), elder)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("DISPUTE"))
                .andExpect(jsonPath("$.data.reportedBy").value(ELDER))
                .andExpect(jsonPath("$.data.decision").doesNotExist());
        call(get(API + "/orders/" + orderId), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("EXCEPTION"));
        expectError(withBody(post(API + "/orders/" + orderId + "/exceptions"), Map.of("kind", "INCOMPLETE", "reason", "再次登记")), worker, 409, 13007);

        String caseId = json.readTree(call(get(API + "/exceptions").param("orderId", orderId), admin)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).at("/data/items/0/caseId").asText();

        // 非管理员不能裁决
        expectError(withBody(post(API + "/exceptions/" + caseId + "/resolve"), Map.of("decision", "TO_CONFIRM", "note", "越权")), worker, 403, 10003);
        expectError(withBody(post(API + "/exceptions/" + caseId + "/resolve"), Map.of("decision", "TO_CONFIRM", "note", "越权")), elder, 403, 10003);

        // 凭证完整 → 管理员退回待确认
        clock(day, "11:10:00");
        call(withBody(post(API + "/exceptions/" + caseId + "/resolve"), Map.of("decision", "TO_CONFIRM", "note", "签到签退完整，退回老人确认")), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.decision").value("TO_CONFIRM"))
                .andExpect(jsonPath("$.data.reviewerId").value(ADMIN))
                .andExpect(jsonPath("$.data.reviewNote").value("签到签退完整，退回老人确认"))
                .andExpect(jsonPath("$.data.reviewedAt").value("2027-02-08T11:10:00+08:00"));
        call(get(API + "/orders/" + orderId), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING_CONFIRM"));

        // 老人确认 → COMPLETED
        clock(day, "11:12:00");
        call(post(API + "/orders/" + orderId + "/confirm"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        call(get(API + "/orders/" + orderId + "/record"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.confirmedAt").value("2027-02-08T11:12:00+08:00"));

        // 评价一次，重复评价保留首次
        clock(day, "11:13:00");
        call(withBody(post(API + "/orders/" + orderId + "/rating"), Map.of("rating", 5, "comment", " 服务很仔细 ")), elder)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rating").value(5))
                .andExpect(jsonPath("$.data.comment").value("服务很仔细"));
        expectError(withBody(post(API + "/orders/" + orderId + "/rating"), Map.of("rating", 4, "comment", "改评价")), elder, 409, 13008);
        call(get(API + "/orders/" + orderId + "/record"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rating").value(5))
                .andExpect(jsonPath("$.data.comment").value("服务很仔细"));

        // 审计完整：异议与裁决可在事件中追溯
        call(get(API + "/orders/" + orderId + "/events"), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(6))
                .andExpect(jsonPath("$.data[3].toStatus").value("EXCEPTION"))
                .andExpect(jsonPath("$.data[4].fromStatus").value("EXCEPTION"))
                .andExpect(jsonPath("$.data[4].toStatus").value("PENDING_CONFIRM"))
                .andExpect(jsonPath("$.data[4].actorId").value(ADMIN))
                .andExpect(jsonPath("$.data[5].toStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data[5].actorId").value(ELDER));

        Evidence evidence = fulfillmentFacade.evidence(order.visit().key()).orElseThrow();
        assertThat(evidence.order().status()).isEqualTo(State.COMPLETED);
        assertThat(evidence.exceptionKinds()).containsExactly("DISPUTE");
        assertThat(evidence.rating()).isEqualTo(5);
        assertThat(evidence.confirmedAt()).isEqualTo(at(day, "11:12:00"));
    }

    // ------------------------------------------------------------------ M3-T09

    @Test
    @org.junit.jupiter.api.Order(9)
    void t09_absentSweepOnlyAllowsTerminateWithoutFabricatedMinutes() throws Exception {
        LocalDate day = LocalDate.of(2027, 2, 9);
        clock(day, "09:00:00");
        Order order = workOrders.create(register(reservation("A-T09", "R-T09", day, "09:00", "11:00", ELDER, WORKER, items())));
        String orderId = order.orderId();
        String admin = token(ADMIN);
        String elder = token(ELDER);

        clock(day, "10:59:59");
        exceptionService.sweepAbsent();
        assertThat(jdbc.queryForObject("SELECT status FROM m3_work_order WHERE order_id = ?", String.class, orderId))
                .isEqualTo("PENDING_VISIT");

        clock(day, "11:00:01");
        assertThat(exceptionService.sweepAbsent()).isGreaterThanOrEqualTo(1);
        assertThat(exceptionService.sweepAbsent()).isZero();
        call(get(API + "/orders/" + orderId), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("EXCEPTION"));
        call(get(API + "/exceptions").param("orderId", orderId), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].kind").value("ABSENT"))
                .andExpect(jsonPath("$.data.items[0].reportedBy").value("SYSTEM"))
                .andExpect(jsonPath("$.data.items[0].reason").value("至服务窗口结束仍未签到"));
        String caseId = json.readTree(call(get(API + "/exceptions").param("orderId", orderId), admin)
                .andReturn().getResponse().getContentAsString()).at("/data/items/0/caseId").asText();

        // 缺勤无签退凭证：不能退回待确认
        expectError(withBody(post(API + "/exceptions/" + caseId + "/resolve"), Map.of("decision", "TO_CONFIRM", "note", "无凭证尝试确认")), admin, 409, 13007);
        call(get(API + "/orders/" + orderId), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("EXCEPTION"));

        // 只可终止，且不补造时长
        clock(day, "11:30:00");
        call(withBody(post(API + "/exceptions/" + caseId + "/resolve"), Map.of("decision", "TERMINATE", "note", "未到达，终止")), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.decision").value("TERMINATE"));
        call(get(API + "/orders/" + orderId), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TERMINATED"));
        call(get(API + "/orders/" + orderId + "/record"), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkinAt").doesNotExist())
                .andExpect(jsonPath("$.data.checkoutAt").doesNotExist())
                .andExpect(jsonPath("$.data.actualMinutes").doesNotExist());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM m3_transition WHERE order_id = ? AND to_status = 'TERMINATED'",
                Integer.class, orderId)).isEqualTo(1);
        assertThat(LOCKS).doesNotContain(order.visit().key().idempotencyKey());
        Evidence evidence = fulfillmentFacade.evidence(order.visit().key()).orElseThrow();
        assertThat(evidence.exceptionKinds()).containsExactly("ABSENT");
        assertThat(evidence.checkinAt()).isNull();
        assertThat(evidence.checkoutAt()).isNull();
    }

    // ------------------------------------------------------------------ M3-T10

    @Test
    @org.junit.jupiter.api.Order(10)
    void t10_ratingUniqueAndConcurrentCancelVersusCheckIn() throws Exception {
        // 数据库唯一约束：已评价工单 O1 不可再写第二条
        assertThatThrownBy(() -> jdbc.update("INSERT INTO m3_rating (order_id, rating, comment) VALUES ('O1', 1, '重复')"))
                .isInstanceOf(DataIntegrityViolationException.class);

        LocalDate day = LocalDate.of(2027, 2, 10);
        clock(day, "09:00:00");
        Order racing = workOrders.create(register(reservation("A-T10", "R-T10", day, "09:00", "11:00", ELDER, WORKER, items())));
        UserPrincipal elderPrincipal = new UserPrincipal(ELDER, RoleCode.ELDER, UserStatus.ACTIVE);
        UserPrincipal workerPrincipal = new UserPrincipal(WORKER, RoleCode.WORKER, UserStatus.ACTIVE);
        PassView pass = fulfillmentService.issueCode(elderPrincipal, racing.orderId());

        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> cancelResult = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                try {
                    workOrders.cancel(racing.visit().key(), "并发撤销");
                    return "OK";
                } catch (BusinessException error) {
                    return "ERR:" + error.code();
                }
            });
            Future<String> checkInResult = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                try {
                    fulfillmentService.checkIn(workerPrincipal, racing.orderId(), pass.code());
                    return "OK";
                } catch (BusinessException error) {
                    return "ERR:" + error.code();
                }
            });
            List<String> outcomes = new ArrayList<>(List.of(cancelResult.get(15, TimeUnit.SECONDS), checkInResult.get(15, TimeUnit.SECONDS)));
            assertThat(outcomes.stream().filter("OK"::equals).count()).isEqualTo(1);
            assertThat(outcomes).contains("ERR:13007");
            assertThat(outcomes).contains("OK");
        } finally {
            pool.shutdownNow();
        }
        String finalStatus = jdbc.queryForObject("SELECT status FROM m3_work_order WHERE order_id = ?", String.class, racing.orderId());
        assertThat(finalStatus).isIn("CANCELLED", "IN_SERVICE");
        assertThat(count("SELECT count(*) FROM m3_transition WHERE order_id = ?", racing.orderId())).isEqualTo(2);
        if ("CANCELLED".equals(finalStatus)) {
            assertThat(count("SELECT count(*) FROM m3_fulfillment_record WHERE order_id = ? AND checkin_at IS NOT NULL", racing.orderId())).isZero();
        } else {
            assertThat(count("SELECT count(*) FROM m3_fulfillment_record WHERE order_id = ? AND checkin_at IS NOT NULL", racing.orderId())).isEqualTo(1);
        }

        // 撤销幂等：重复撤销不新增事件；已签到工单不可撤销；取消后同键重放不复活
        clock(day, "09:10:00");
        Order cancellable = workOrders.create(register(reservation("A-T10-C", "R-T10-C", day, "09:00", "11:00", ELDER, WORKER, items())));
        workOrders.cancel(cancellable.visit().key(), "老人取消");
        workOrders.cancel(cancellable.visit().key(), "再次取消");
        assertThat(count("SELECT count(*) FROM m3_transition WHERE order_id = ?", cancellable.orderId())).isEqualTo(2);
        Order replayed = workOrders.create(cancellable.visit());
        assertThat(replayed.orderId()).isEqualTo(cancellable.orderId());
        assertThat(replayed.status()).isEqualTo(State.CANCELLED);

        Order started = workOrders.create(register(reservation("A-T10-S", "R-T10-S", day, "09:00", "11:00", ELDER, WORKER, items())));
        PassView startedPass = fulfillmentService.issueCode(elderPrincipal, started.orderId());
        fulfillmentService.checkIn(workerPrincipal, started.orderId(), startedPass.code());
        expectCode(() -> workOrders.cancel(started.visit().key(), "服务中撤销"), 13007);
        assertThat(jdbc.queryForObject("SELECT status FROM m3_work_order WHERE order_id = ?", String.class, started.orderId()))
                .isEqualTo("IN_SERVICE");
    }

    // ------------------------------------------------------------------ M3-T11

    @Test
    @org.junit.jupiter.api.Order(11)
    void t11_bothSourcesEvidenceHistoryAndContractMonthBoundary() throws Exception {
        String elder = token(ELDER);
        String worker = token(WORKER);

        // 预约来源：全流程正常完成并评价
        LocalDate reservationDay = LocalDate.of(2027, 3, 1);
        clock(reservationDay, "08:30:00");
        Order reservationOrder = workOrders.create(register(reservation("A-T11", "R-T11", reservationDay, "09:00", "11:00", ELDER, WORKER, items())));
        String rid = reservationOrder.orderId();
        clock(reservationDay, "09:00:00");
        String code = issueCode(rid, elder);
        call(withBody(post(API + "/orders/" + rid + "/check-in"), Map.of("code", code)), worker).andExpect(status().isOk());
        clock(reservationDay, "11:00:00");
        call(withBody(post(API + "/orders/" + rid + "/check-out"), Map.of("summary", "完成日常保洁与洗护")), worker).andExpect(status().isOk());
        clock(reservationDay, "11:05:00");
        call(post(API + "/orders/" + rid + "/confirm"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        clock(reservationDay, "11:06:00");
        call(withBody(post(API + "/orders/" + rid + "/rating"), Map.of("rating", 4, "comment", "准时细心")), elder)
                .andExpect(status().isOk());

        Evidence reservationEvidence = fulfillmentFacade.evidence(reservationOrder.visit().key()).orElseThrow();
        assertThat(reservationEvidence.order().status()).isEqualTo(State.COMPLETED);
        assertThat(reservationEvidence.order().orderId()).isEqualTo(rid);
        assertThat(reservationEvidence.checkinAt()).isEqualTo(at(reservationDay, "09:00:00"));
        assertThat(reservationEvidence.checkoutAt()).isEqualTo(at(reservationDay, "11:00:00"));
        assertThat(reservationEvidence.confirmedAt()).isEqualTo(at(reservationDay, "11:05:00"));
        assertThat(reservationEvidence.exceptionKinds()).isEmpty();
        assertThat(reservationEvidence.rating()).isEqualTo(4);

        call(get(API + "/orders/" + rid + "/events"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(4))
                .andExpect(jsonPath("$.data[0].fromStatus").doesNotExist())
                .andExpect(jsonPath("$.data[0].toStatus").value("PENDING_VISIT"))
                .andExpect(jsonPath("$.data[0].actorId").value("SYSTEM"))
                .andExpect(jsonPath("$.data[1].toStatus").value("IN_SERVICE"))
                .andExpect(jsonPath("$.data[1].actorId").value(WORKER))
                .andExpect(jsonPath("$.data[2].toStatus").value("PENDING_CONFIRM"))
                .andExpect(jsonPath("$.data[3].toStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data[3].actorId").value(ELDER));

        // 合同来源：同样结构、同样正常完成（未评价 rating 为空）
        LocalDate contractDay = LocalDate.of(2027, 3, 2);
        clock(contractDay, "08:30:00");
        Order contractOrder = workOrders.create(register(contract("V-T11", "C-T11", "P-T11", contractDay, "09:00", "11:00", ELDER, WORKER, items())));
        UserPrincipal elderPrincipal = new UserPrincipal(ELDER, RoleCode.ELDER, UserStatus.ACTIVE);
        UserPrincipal workerPrincipal = new UserPrincipal(WORKER, RoleCode.WORKER, UserStatus.ACTIVE);
        clock(contractDay, "09:00:00");
        PassView pass = fulfillmentService.issueCode(elderPrincipal, contractOrder.orderId());
        fulfillmentService.checkIn(workerPrincipal, contractOrder.orderId(), pass.code());
        clock(contractDay, "11:00:00");
        fulfillmentService.checkOut(workerPrincipal, contractOrder.orderId(), "合同约定内容完成");
        clock(contractDay, "11:02:00");
        fulfillmentService.complete(elderPrincipal, contractOrder.orderId());

        Evidence contractEvidence = fulfillmentFacade.evidence(contractOrder.visit().key()).orElseThrow();
        assertThat(contractEvidence.order().status()).isEqualTo(State.COMPLETED);
        assertThat(contractEvidence.checkinAt()).isNotNull();
        assertThat(contractEvidence.checkoutAt()).isNotNull();
        assertThat(contractEvidence.confirmedAt()).isNotNull();
        assertThat(contractEvidence.exceptionKinds()).isEmpty();
        assertThat(contractEvidence.rating()).isNull();

        // 合同按月取数：服务日期落入 [from, to)
        clock(LocalDate.of(2027, 3, 1), "08:00:00");
        Visit march = register(contract("V-T11-M3", "C-T11-MONTH", "P-T11-MONTH", LocalDate.of(2027, 3, 30), "09:00", "11:00", ELDER, WORKER, items()));
        Visit aprilFirst = register(contract("V-T11-A1", "C-T11-MONTH", "P-T11-MONTH", LocalDate.of(2027, 4, 1), "09:00", "11:00", ELDER, WORKER, items()));
        Visit aprilLater = register(contract("V-T11-A2", "C-T11-MONTH", "P-T11-MONTH", LocalDate.of(2027, 4, 15), "09:00", "11:00", ELDER, WORKER, items()));
        workOrders.createAll(List.of(march, aprilFirst, aprilLater));

        assertThat(fulfillmentFacade.contractEvidence("C-T11-MONTH", LocalDate.of(2027, 3, 1), LocalDate.of(2027, 4, 1)))
                .extracting(evidence -> evidence.order().visit().key().visitId())
                .containsExactly("V-T11-M3");
        assertThat(fulfillmentFacade.contractEvidence("C-T11-MONTH", LocalDate.of(2027, 4, 1), LocalDate.of(2027, 5, 1)))
                .extracting(evidence -> evidence.order().visit().key().visitId())
                .containsExactly("V-T11-A1", "V-T11-A2");
        assertThat(fulfillmentFacade.contractEvidence("C-T11-MONTH", LocalDate.of(2027, 4, 1), LocalDate.of(2027, 4, 1))).isEmpty();

        // 历史统计：与该劳务全部有效评分及共同完成数一致
        Double expectedAverage = jdbc.queryForObject("SELECT avg(r.rating)::float8 FROM m3_rating r JOIN m3_work_order o "
                + "ON o.order_id = r.order_id WHERE o.worker_id = ? AND o.status = 'COMPLETED'", Double.class, WORKER);
        int expectedReviews = jdbc.queryForObject("SELECT count(*) FROM m3_rating r JOIN m3_work_order o "
                + "ON o.order_id = r.order_id WHERE o.worker_id = ? AND o.status = 'COMPLETED'", Integer.class, WORKER);
        int expectedTogether = jdbc.queryForObject("SELECT count(*) FROM m3_work_order WHERE worker_id = ? AND elder_id = ? "
                + "AND status = 'COMPLETED'", Integer.class, WORKER, ELDER);
        History history = fulfillmentFacade.history(ELDER, WORKER);
        assertThat(history.averageStars()).isEqualTo(expectedAverage);
        assertThat(history.reviews()).isEqualTo(expectedReviews);
        assertThat(history.completedTogether()).isEqualTo(expectedTogether);
        assertThat(history.reviews()).isGreaterThanOrEqualTo(2);
        assertThat(history.completedTogether()).isGreaterThanOrEqualTo(2);

        History empty = fulfillmentFacade.history(ELDER_2, WORKER_3);
        assertThat(empty.averageStars()).isZero();
        assertThat(empty.reviews()).isZero();
        assertThat(empty.completedTogether()).isZero();
    }

    // ------------------------------------------------------------------ helpers

    private static List<Item> items() {
        return List.of(new Item("SVC-01", 80), new Item("SVC-02", 40));
    }

    private static Visit reservation(String visitId, String sourceId, LocalDate date, String start, String end,
                                     String elderId, String workerId, List<Item> items) {
        return new Visit(new Key(Source.RESERVATION, visitId), sourceId, null, elderId, workerId,
                new Window(date, LocalTime.parse(start), LocalTime.parse(end)), items);
    }

    private static Visit contract(String visitId, String contractId, String planId, LocalDate date, String start,
                                  String end, String elderId, String workerId, List<Item> items) {
        return new Visit(new Key(Source.CONTRACT, visitId), contractId, planId, elderId, workerId,
                new Window(date, LocalTime.parse(start), LocalTime.parse(end)), items);
    }

    /** 在测试替身中登记来源与时间锁。 */
    private Visit register(Visit visit) {
        switch (visit.key().sourceType()) {
            case RESERVATION -> ASSIGNMENTS.put(visit.key().visitId(), visit);
            case CONTRACT -> OCCURRENCES.put(visit.key().visitId(), visit);
        }
        LOCKS.add(visit.key().idempotencyKey());
        return visit;
    }

    private static void clock(LocalDate date, String time) {
        CLOCK.set(at(date, time));
    }

    private static Instant at(LocalDate date, String time) {
        return OffsetDateTime.of(date, LocalTime.parse(time), OFFSET).toInstant();
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private void expectCode(Runnable action, int code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.code()).isEqualTo(code));
    }

    private String token(String userId) throws Exception {
        String response = mvc.perform(post("/api/common/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("account", userId, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).at("/data/token").asText();
    }

    private String issueCode(String orderId, String token) throws Exception {
        String response = call(post(API + "/orders/" + orderId + "/code"), token)
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Trace-Id"))
                .andExpect(jsonPath("$.data.code").exists())
                .andExpect(jsonPath("$.data.expiresAt").exists())
                .andReturn().getResponse().getContentAsString();
        JsonNode body = json.readTree(response);
        return body.at("/data/code").asText();
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token) throws Exception {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request);
    }

    private MockHttpServletRequestBuilder withBody(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
    }

    private void expectError(MockHttpServletRequestBuilder request, String token, int httpStatus, int code) throws Exception {
        call(request, token).andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    // ------------------------------------------------------------------ clock & stubs

    static final class MutableClock extends Clock {
        private volatile Instant instant = Instant.parse("2027-01-01T00:00:00Z");

        void set(Instant value) {
            this.instant = value;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.ofHours(8);
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class StubConfig {
        @Bean
        @Primary
        Clock testClock() {
            return CLOCK;
        }

        @Bean
        @Primary
        ReservationFacade reservationFacade() {
            return assignmentId -> Optional.ofNullable(ASSIGNMENTS.get(assignmentId));
        }

        @Bean
        @Primary
        ContractFacade contractFacade() {
            return new ContractFacade() {
                @Override
                public Optional<Visit> occurrence(String visitId) {
                    return Optional.ofNullable(OCCURRENCES.get(visitId));
                }

                @Override
                public Optional<ContractSummary> contract(String contractId) {
                    return Optional.empty();
                }
            };
        }

        @Bean
        @Primary
        TimeResourceFacade timeResourceFacade() {
            return new TimeResourceFacade() {
                @Override
                public List<Conflict> check(List<Visit> visits) {
                    return List.of();
                }

                @Override
                public void lockAll(List<Visit> visits) {
                    visits.forEach(visit -> LOCKS.add(visit.key().idempotencyKey()));
                }

                @Override
                public void release(Key key) {
                    LOCKS.remove(key.idempotencyKey());
                }

                @Override
                public boolean holds(Visit visit) {
                    return LOCKS.contains(visit.key().idempotencyKey());
                }
            };
        }
    }

    // ------------------------------------------------------------------ PostgreSQL 16 fixture

    private record Pg16Fixture(String baseUrl, String username, String password, String schema) {
        static Pg16Fixture create() {
            String address = env("PG_HOST", "127.0.0.1") + ":" + env("PG_PORT", "5432");
            var fixture = new Pg16Fixture("jdbc:postgresql://" + address + "/" + env("PG_DATABASE", "home_care"),
                    env("PG_USER", "home_care"), env("PG_PASSWORD", "home_care"),
                    "m3_test_" + UUID.randomUUID().toString().replace("-", ""));
            boolean created = false;
            try (Connection connection = fixture.open(); var statement = connection.createStatement()) {
                try (var result = statement.executeQuery("SELECT current_setting('server_version_num')::int")) {
                    if (!result.next() || result.getInt(1) / 10_000 != 16) {
                        throw new IllegalStateException("M3 integration tests require a PostgreSQL 16 server");
                    }
                }
                statement.execute("CREATE SCHEMA " + fixture.schema());
                created = true;
                statement.execute("SET search_path TO " + fixture.schema());
                ScriptUtils.executeSqlScript(connection, sqlFile("platform", "01_schema.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("platform", "02_seed.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("fulfillment", "01_schema.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("fulfillment", "02_seed.sql"));
                return fixture;
            } catch (RuntimeException | SQLException failure) {
                if (created) {
                    try {
                        fixture.dropSchema();
                    } catch (SQLException cleanup) {
                        failure.addSuppressed(cleanup);
                    }
                }
                throw new IllegalStateException("Could not initialize the isolated PostgreSQL 16 test schema", failure);
            }
        }

        String schemaUrl() {
            return baseUrl + "?connectTimeout=3&currentSchema=" + schema;
        }

        void dropSchema() throws SQLException {
            try (Connection connection = open(); var statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            }
        }

        private Connection open() throws SQLException {
            return DriverManager.getConnection(baseUrl + "?connectTimeout=3", username, password);
        }

        private static String env(String key, String fallback) {
            return System.getenv().getOrDefault(key, fallback);
        }

        private static FileSystemResource sqlFile(String module, String filename) {
            for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
                Path path = dir.resolve("backend/src/main/resources/db/" + module).resolve(filename);
                if (Files.isRegularFile(path)) {
                    return new FileSystemResource(path);
                }
            }
            throw new IllegalStateException("Could not locate database script " + module + "/" + filename);
        }
    }
}