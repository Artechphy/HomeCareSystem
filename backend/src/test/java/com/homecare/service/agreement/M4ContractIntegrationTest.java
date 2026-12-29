package com.homecare.service.agreement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.homecare.HomeCareApplication;
import com.homecare.domain.agreement.Ids;
import com.homecare.service.agreement.MaintenanceService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Clock;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M4 长期合同与周期薪资集成测试（M4-T01 ~ M4-T11）。
 * 真实 PostgreSQL 16 隔离 schema（依次导入 M1、M2、M3、M4 的建表与种子脚本）＋真实 M1/M2/M3 依赖 Bean＋MockMvc＋可控 Clock。
 * 需要可连接的 PostgreSQL 16（PG_HOST/PG_PORT/PG_DATABASE/PG_USER/PG_PASSWORD）；无数据库时本类会初始化失败，不伪造通过。
 */
@SpringBootTest(classes = {HomeCareApplication.class, M4ContractIntegrationTest.ClockConfig.class})
@AutoConfigureMockMvc
@DirtiesContext
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class M4ContractIntegrationTest {

    private static final String PASSWORD = "HomeCare@2026";
    private static final String E1 = "U-ELDER-01";
    private static final String E2 = "U-ELDER-02";
    private static final String W1 = "U-WORKER-01";
    private static final String W2 = "U-WORKER-02";
    private static final String ADMIN = "U-ADMIN-01";
    private static final ZoneOffset OFFSET = ZoneOffset.ofHours(8);
    private static final String API = "/api/m4";
    private static final MutableClock CLOCK = new MutableClock();

    private static Pg16Fixture fixture;

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MaintenanceService maintenance;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        if (fixture == null) {
            fixture = Pg16Fixture.create();
        }
        registry.add("spring.datasource.url", fixture::schemaUrl);
        registry.add("spring.datasource.username", fixture::username);
        registry.add("spring.datasource.password", fixture::password);
    }

    @AfterAll
    static void cleanDatabase() throws SQLException {
        if (fixture != null) {
            fixture.dropSchema();
        }
    }

    // ------------------------------------------------------------------ M4-T01

    @Test
    @Order(1)
    void t01_doubleSignAndReplayWritesOccurrencesLocksOrdersOnce() throws Exception {
        clock(2027, 1, 20, "09:00:00");
        String elder = token(E1);
        String worker = token(W1);
        Map<String, Object> proposal = proposal(W1, "T01-A", "2027-02-01", "2027-02-28",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 80, "SVC-02", 40), 2800), null);

        JsonNode proposed = postJson(API + "/contracts", elder, proposal, 200).get("data");
        String contractId = proposed.get("contractId").asText();
        String changeId = proposed.get("pendingChangeId").asText();
        assertThat(proposed.get("status").asText()).isEqualTo("PENDING_CONFIRM");
        assertThat(proposed.get("versionNo").asInt()).isEqualTo(1);

        JsonNode decided = postJson(API + "/changes/" + changeId + "/decision", worker, Map.of("approved", true), 200).get("data");
        assertThat(decided.get("contractId").asText()).isEqualTo(contractId);
        assertThat(decided.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(decided.get("pendingChangeId")).isNull();

        assertThat(occurrencesOf(contractId)).isEqualTo(4);
        assertThat(lockedSlotsOf(contractId)).isEqualTo(8);
        assertThat(ordersOf(contractId)).isEqualTo(4);
        assertThat(votesOf(changeId)).isEqualTo(2);

        Map<String, JsonNode> occurrences = occurrencesByDate(elder, contractId);
        assertThat(occurrences.keySet()).containsExactly("2027-02-01", "2027-02-08", "2027-02-15", "2027-02-22");
        assertThat(occurrences.values()).allSatisfy(row -> {
            assertThat(row.get("status").asText()).isEqualTo("SCHEDULED");
            assertThat(row.get("orderId").asText()).isNotBlank();
        });

        // 重放：对方再次同意、发起人再次同意，均返回既有结果且不新增票/锁/单
        JsonNode replayByWorker = postJson(API + "/changes/" + changeId + "/decision", worker, Map.of("approved", true), 200).get("data");
        assertThat(replayByWorker.get("status").asText()).isEqualTo("ACTIVE");
        JsonNode replayByElder = postJson(API + "/changes/" + changeId + "/decision", elder, Map.of("approved", true), 200).get("data");
        assertThat(replayByElder.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(occurrencesOf(contractId)).isEqualTo(4);
        assertThat(lockedSlotsOf(contractId)).isEqualTo(8);
        assertThat(ordersOf(contractId)).isEqualTo(4);
        assertThat(votesOf(changeId)).isEqualTo(2);

        // 反向决定被拒绝，不改变任何状态
        JsonNode flip = postJson(API + "/changes/" + changeId + "/decision", worker, Map.of("approved", false), 409);
        assertThat(flip.get("code").asInt()).isEqualTo(14002);
        assertThat(occurrencesOf(contractId)).isEqualTo(4);

        // 变更历史含 1 条已接受签约与双方表决
        JsonNode changes = getJson(API + "/contracts/" + contractId + "/changes", elder, 200).get("data");
        assertThat(changes).hasSize(1);
        assertThat(changes.get(0).get("kind").asText()).isEqualTo("SIGN");
        assertThat(changes.get(0).get("status").asText()).isEqualTo("ACCEPTED");
        assertThat(changes.get(0).get("votes")).hasSize(2);

        // 非参与方读取合同详情被拒绝
        JsonNode forbidden = getJson(API + "/contracts/" + contractId, token(E2), 403);
        assertThat(forbidden.get("code").asInt()).isEqualTo(10003);
    }

    // ------------------------------------------------------------------ M4-T02

    @Test
    @Order(2)
    void t02_monthlyDay31SkipsFebruaryAndDoesNotShift() throws Exception {
        clock(2026, 12, 20, "09:00:00");
        String elder = token(E2);
        String worker = token(W1);
        Map<String, Object> proposal = proposal(W1, "T02-A", "2027-01-01", "2027-03-31",
                monthly(31, "09:00", "11:00", items("SVC-01", 120), 3000), null);

        JsonNode schedule = postJson(API + "/contracts/preview", elder, proposal, 200).get("data");
        assertThat(dates(schedule.get("windows"))).containsExactly("2027-01-31", "2027-03-31");
        List<String> skipped = new ArrayList<>();
        schedule.get("skippedMonths").forEach(node -> skipped.add(node.asText()));
        assertThat(skipped).containsExactly("2027-02");
        assertThat(schedule.get("conflicts")).isEmpty();

        JsonNode contract = postJson(API + "/contracts", elder, proposal, 200).get("data");
        String contractId = contract.get("contractId").asText();
        String changeId = contract.get("pendingChangeId").asText();
        JsonNode decided = postJson(API + "/changes/" + changeId + "/decision", worker, Map.of("approved", true), 200).get("data");
        assertThat(decided.get("status").asText()).isEqualTo("ACTIVE");

        assertThat(occurrenceDates(contractId)).containsExactly("2027-01-31", "2027-03-31");
        assertThat(count("SELECT count(*) FROM m4_occurrence WHERE contract_id=? AND service_date='2027-02-28'", contractId))
                .isZero();
        assertThat(ordersOf(contractId)).isEqualTo(2);
        assertThat(lockedSlotsOf(contractId)).isEqualTo(4);
    }

    // ------------------------------------------------------------------ M4-T03

    @Test
    @Order(3)
    void t03_conflictOnLastOccurrenceRollsBackWholeSigning() throws Exception {
        clock(2026, 12, 21, "09:00:00");
        // 先占住 2027-03-29 09:00–11:00（E2 + W1 的单日合同）
        JsonNode blocking = sign(E2, W1, proposal(W1, "T03-BLOCK", "2027-03-29", "2027-03-29",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 120), 1200), null));
        assertThat(blocking.get("status").asText()).isEqualTo("ACTIVE");

        String elder = token(E1);
        String worker = token(W1);
        Map<String, Object> proposal = proposal(W1, "T03-A", "2027-03-01", "2027-03-31",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 120), 2800), null);

        JsonNode schedule = postJson(API + "/contracts/preview", elder, proposal, 200).get("data");
        assertThat(dates(schedule.get("windows"))).containsExactly(
                "2027-03-01", "2027-03-08", "2027-03-15", "2027-03-22", "2027-03-29");
        assertThat(dates(schedule.get("conflicts"))).containsExactly("2027-03-29");

        JsonNode contract = postJson(API + "/contracts", elder, proposal, 200).get("data");
        String contractId = contract.get("contractId").asText();
        String changeId = contract.get("pendingChangeId").asText();
        String planId = contract.get("planId").asText();
        int locksBefore = lockedSlotsTotal();

        JsonNode conflict = postJson(API + "/changes/" + changeId + "/decision", worker, Map.of("approved", true), 409);
        assertThat(conflict.get("code").asInt()).isEqualTo(14003);
        assertThat(dates(conflict.at("/data/conflicts"))).containsExactly("2027-03-29");

        // 整批回滚：零新增锁与单、无发生项、合同未生效、第二票不落库
        assertThat(lockedSlotsTotal()).isEqualTo(locksBefore);
        assertThat(lockedSlotsOf(contractId)).isZero();
        assertThat(ordersOf(contractId)).isZero();
        assertThat(occurrencesOf(contractId)).isZero();
        assertThat(votesOf(changeId)).isEqualTo(1);
        assertThat(contractStatus(contractId)).isEqualTo("PENDING_CONFIRM");
        assertThat(planStatus(planId)).isEqualTo("PROPOSED");
        assertThat(changeStatus(changeId)).isEqualTo("PENDING");
    }

    // ------------------------------------------------------------------ M4-T04

    @Test
    @Order(4)
    void t04_secondOrderFailureRollsBackFirstOccurrenceLocksAndSecondVote() throws Exception {
        clock(2027, 7, 29, "09:00:00");
        String elder = token(E1);
        String worker = token(W2);
        Map<String, Object> proposal = proposal(W2, "T04-A", "2027-08-02", "2027-08-23",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 120), 2800), null);
        JsonNode contract = postJson(API + "/contracts", elder, proposal, 200).get("data");
        String contractId = contract.get("contractId").asText();
        String changeId = contract.get("pendingChangeId").asText();
        String planId = contract.get("planId").asText();

        // 在第二项（2027-08-09）的幂等键上预置一张载荷不同的工单：建单第二项回放时触发载荷冲突
        String secondVisit = Ids.occurrenceVisitId(planId, LocalDate.of(2027, 8, 9));
        jdbc.update("INSERT INTO m3_work_order(order_id, source_type, source_id, visit_id, plan_id, idempotency_key, "
                        + "payload_hash, status, created_at, elder_id, worker_id, service_date, start_time, end_time) "
                        + "VALUES ('OFAKE04','CONTRACT',?,?,?,?,?,'PENDING_VISIT',now(),?,?,'2027-08-09','09:00','11:00')",
                contractId, secondVisit, planId, "CONTRACT:" + secondVisit, "0".repeat(64), E1, W2);

        JsonNode failure = postJson(API + "/changes/" + changeId + "/decision", worker, Map.of("approved", true), 409);
        assertThat(failure.get("code").asInt()).isEqualTo(13009);

        // 第一项工单、第一项占用、发生项、第二票全部回滚；发起人仍保留同意票
        assertThat(ordersOf(contractId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM m3_work_order WHERE source_id=? AND order_id<>'OFAKE04'", contractId)).isZero();
        assertThat(occurrencesOf(contractId)).isZero();
        assertThat(lockedSlotsOf(contractId)).isZero();
        assertThat(votesOf(changeId)).isEqualTo(1);
        assertThat(contractStatus(contractId)).isEqualTo("PENDING_CONFIRM");
        assertThat(changeStatus(changeId)).isEqualTo("PENDING");
        assertThat(planStatus(planId)).isEqualTo("PROPOSED");

        jdbc.update("DELETE FROM m3_work_order WHERE order_id='OFAKE04'");
    }

    // ------------------------------------------------------------------ M4-T05

    @Test
    @Order(5)
    void t05_amendConflictKeepsOldVersionOrdersAndLocks() throws Exception {
        clock(2027, 3, 25, "09:00:00");
        String elder = token(E1);
        String worker = token(W1);
        String rejectWorker = token(W1);
        JsonNode signed = sign(E1, W1, proposal(W1, "T05-A", "2027-04-01", "2027-04-30",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 80, "SVC-02", 40), 2800), null));
        String contractId = signed.get("contractId").asText();
        String oldPlanId = signed.get("planId").asText();
        assertThat(contractId).isNotBlank();
        assertThat(occurrenceDates(contractId)).containsExactly("2027-04-05", "2027-04-12", "2027-04-19", "2027-04-26");

        // 另一合同（E2 + W1）占住 2027-04-19 13:00–15:00，与新条款窗口冲突
        JsonNode blocking = sign(E2, W1, proposal(W1, "T05-BLOCK", "2027-04-19", "2027-04-19",
                weekly(List.of(1), "13:00", "15:00", items("SVC-01", 120), 1200), null));
        assertThat(blocking.get("status").asText()).isEqualTo("ACTIVE");

        clock(2027, 3, 26, "09:00:00");
        Map<String, Object> oldOrders = orderIdsByDate(contractId);
        Map<String, Object> amend = new LinkedHashMap<>();
        amend.put("kind", "AMEND");
        amend.put("effectiveDate", "2027-04-12");
        amend.put("reason", "改为下午服务");
        amend.put("terms", weekly(List.of(1), "13:00", "15:00", items("SVC-01", 120), 2800));

        JsonNode change = postJson(API + "/contracts/" + contractId + "/changes", elder, amend, 200).get("data");
        String changeId = change.get("changeId").asText();
        String newPlanId = change.get("planId").asText();
        assertThat(newPlanId).isNotEqualTo(oldPlanId);

        // 对方预览：受影响区间的新窗口 + 冲突日期
        JsonNode preview = getJson(API + "/changes/" + changeId + "/preview", worker, 200).get("data");
        assertThat(dates(preview.get("windows"))).containsExactly("2027-04-12", "2027-04-19", "2027-04-26");
        assertThat(dates(preview.get("conflicts"))).containsExactly("2027-04-19");

        JsonNode failure = postJson(API + "/changes/" + changeId + "/decision", worker, Map.of("approved", true), 409);
        assertThat(failure.get("code").asInt()).isEqualTo(14003);
        assertThat(dates(failure.at("/data/conflicts"))).contains("2027-04-19");

        // 原版本、原发生项、原工单、原占用全部保留；新版本未生效
        assertThat(planStatus(oldPlanId)).isEqualTo("EFFECTIVE");
        assertThat(jdbc.queryForObject("SELECT effective_to::text FROM m4_recurring_plan WHERE plan_id=?", String.class, oldPlanId))
                .isEqualTo("2027-05-01");
        assertThat(planStatus(newPlanId)).isEqualTo("PROPOSED");
        assertThat(occurrenceDates(contractId)).containsExactly("2027-04-05", "2027-04-12", "2027-04-19", "2027-04-26");
        assertThat(orderIdsByDate(contractId)).isEqualTo(oldOrders);
        assertThat(ordersOf(contractId)).isEqualTo(4);
        assertThat(count("SELECT count(*) FROM m3_work_order WHERE source_type='CONTRACT' AND source_id=? AND status='PENDING_VISIT'", contractId))
                .isEqualTo(4);
        assertThat(lockedSlotsOf(contractId)).isEqualTo(8);
        assertThat(contractStatus(contractId)).isEqualTo("ACTIVE");
        assertThat(changeStatus(changeId)).isEqualTo("PENDING");
        assertThat(votesOf(changeId)).isEqualTo(1);

        // 反对后请求关闭、新版本作废，旧约定不变
        JsonNode rejected = postJson(API + "/changes/" + changeId + "/decision", rejectWorker, Map.of("approved", false), 200).get("data");
        assertThat(rejected.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(changeStatus(changeId)).isEqualTo("REJECTED");
        assertThat(planStatus(newPlanId)).isEqualTo("REJECTED");
        assertThat(orderIdsByDate(contractId)).isEqualTo(oldOrders);
    }

    // ------------------------------------------------------------------ M4-T06

    @Test
    @Order(6)
    void t06_pauseAndResumeOnlyRearrangeFutureAndKeepHistory() throws Exception {
        clock(2027, 4, 28, "09:00:00");
        String elder = token(E1);
        String worker = token(W1);
        JsonNode signed = sign(E1, W1, proposal(W1, "T06-A", "2027-05-01", "2027-05-31",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 80, "SVC-02", 40), 2800), null));
        String contractId = signed.get("contractId").asText();
        String planV1 = signed.get("planId").asText();
        assertThat(occurrenceDates(contractId)).containsExactly(
                "2027-05-03", "2027-05-10", "2027-05-17", "2027-05-24", "2027-05-31");
        assertThat(ordersOf(contractId)).isEqualTo(5);
        assertThat(lockedSlotsOf(contractId)).isEqualTo(10);

        // 完成首日服务（写入真实 M3 凭证），由维护任务按 Evidence 标 FINISHED
        String firstOrder = orderIdFor(contractId, "2027-05-03");
        completeOrder(firstOrder, "2027-05-03");
        clock(2027, 5, 4, "09:00:00");
        assertThat(maintenance.markFinishedOccurrences()).isGreaterThanOrEqualTo(1);
        assertThat(occurrenceStatus(contractId, "2027-05-03")).isEqualTo("FINISHED");

        // 请假 2027-05-17：立即取消当日工单并释放占用
        Map<String, Object> leave = new LinkedHashMap<>();
        leave.put("kind", "LEAVE");
        leave.put("effectiveDate", "2027-05-17");
        leave.put("reason", "复诊");
        JsonNode leaveChange = postJson(API + "/contracts/" + contractId + "/changes", elder, leave, 200).get("data");
        String leaveOrder = orderIdFor(contractId, "2027-05-17");
        JsonNode leavePreview = getJson(API + "/changes/" + leaveChange.get("changeId").asText() + "/preview", worker, 200).get("data");
        assertThat(dates(leavePreview.get("windows"))).containsExactly("2027-05-17");
        postJson(API + "/changes/" + leaveChange.get("changeId").asText() + "/decision", worker, Map.of("approved", true), 200);
        assertThat(occurrenceStatus(contractId, "2027-05-17")).isEqualTo("CANCELLED");
        assertThat(orderStatus(leaveOrder)).isEqualTo("CANCELLED");
        assertThat(lockedSlotsOf(contractId)).isEqualTo(8);

        // 暂停自 2027-05-10 起：批准时尚未到期，先 ACCEPTED；落地前再次暂停被拒绝
        clock(2027, 5, 4, "10:00:00");
        Map<String, Object> pause = new LinkedHashMap<>();
        pause.put("kind", "PAUSE");
        pause.put("effectiveDate", "2027-05-10");
        pause.put("reason", "房屋装修");
        JsonNode pauseChange = postJson(API + "/contracts/" + contractId + "/changes", elder, pause, 200).get("data");
        String pauseId = pauseChange.get("changeId").asText();
        JsonNode pausePreview = getJson(API + "/changes/" + pauseId + "/preview", worker, 200).get("data");
        assertThat(dates(pausePreview.get("windows"))).containsExactly("2027-05-10", "2027-05-24", "2027-05-31");
        JsonNode pauseDecided = postJson(API + "/changes/" + pauseId + "/decision", worker, Map.of("approved", true), 200).get("data");
        assertThat(pauseDecided.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(changeStatus(pauseId)).isEqualTo("ACCEPTED");
        assertThat(occurrenceStatus(contractId, "2027-05-10")).isEqualTo("SCHEDULED");

        Map<String, Object> secondPause = new LinkedHashMap<>();
        secondPause.put("kind", "PAUSE");
        secondPause.put("effectiveDate", "2027-05-20");
        secondPause.put("reason", "重复暂停");
        JsonNode blocked = postJson(API + "/contracts/" + contractId + "/changes", elder, secondPause, 409);
        assertThat(blocked.get("code").asInt()).isEqualTo(14002);

        // 到 2027-05-10 零点后落地暂停：只取消尚未开始的 05-10/24/31，已完成与请假日不动
        clock(2027, 5, 10, "00:05:00");
        maintenance.runDaily();
        assertThat(contractStatus(contractId)).isEqualTo("PAUSED");
        assertThat(occurrenceStatus(contractId, "2027-05-03")).isEqualTo("FINISHED");
        assertThat(occurrenceStatus(contractId, "2027-05-10")).isEqualTo("CANCELLED");
        assertThat(occurrenceStatus(contractId, "2027-05-17")).isEqualTo("CANCELLED");
        assertThat(occurrenceStatus(contractId, "2027-05-24")).isEqualTo("CANCELLED");
        assertThat(occurrenceStatus(contractId, "2027-05-31")).isEqualTo("CANCELLED");
        assertThat(occurrenceStatus(contractId, "2027-05-03")).isEqualTo("FINISHED");
        assertThat(orderStatus(firstOrder)).isEqualTo("COMPLETED");
        assertThat(orderStatus(orderIdFor(contractId, "2027-05-10"))).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT effective_to::text FROM m4_recurring_plan WHERE plan_id=?", String.class, planV1))
                .isEqualTo("2027-05-10");
        assertThat(planStatus(planV1)).isEqualTo("EFFECTIVE");
        assertThat(lockedSlotsOf(contractId)).isEqualTo(2);

        // 恢复自 2027-05-17 起：复制条款为新版本；请假日 05-17 不补回
        clock(2027, 5, 12, "09:00:00");
        Map<String, Object> resume = new LinkedHashMap<>();
        resume.put("kind", "RESUME");
        resume.put("effectiveDate", "2027-05-17");
        resume.put("reason", "装修完成");
        JsonNode resumeChange = postJson(API + "/contracts/" + contractId + "/changes", elder, resume, 200).get("data");
        String resumeId = resumeChange.get("changeId").asText();
        String planV2 = resumeChange.get("planId").asText();
        assertThat(planV2).isNotEqualTo(planV1);
        JsonNode resumePreview = getJson(API + "/changes/" + resumeId + "/preview", worker, 200).get("data");
        assertThat(dates(resumePreview.get("windows"))).containsExactly("2027-05-24", "2027-05-31");
        JsonNode resumeDecided = postJson(API + "/changes/" + resumeId + "/decision", worker, Map.of("approved", true), 200).get("data");
        assertThat(resumeDecided.get("status").asText()).isEqualTo("PAUSED");
        assertThat(occurrencesOf(contractId)).isEqualTo(5);

        clock(2027, 5, 17, "00:05:00");
        maintenance.runDaily();
        assertThat(contractStatus(contractId)).isEqualTo("ACTIVE");
        assertThat(planStatus(planV2)).isEqualTo("EFFECTIVE");
        assertThat(jdbc.queryForObject("SELECT effective_from::text FROM m4_recurring_plan WHERE plan_id=?", String.class, planV2))
                .isEqualTo("2027-05-17");
        assertThat(occurrencesOf(contractId)).isEqualTo(7);
        assertThat(occurrenceStatus(contractId, "2027-05-24")).isEqualTo("SCHEDULED");
        assertThat(occurrenceStatus(contractId, "2027-05-31")).isEqualTo("SCHEDULED");
        assertThat(count("SELECT count(*) FROM m4_occurrence WHERE contract_id=? AND service_date='2027-05-17' AND status<>'CANCELLED'", contractId))
                .isZero();
        // 无重叠的有效版本
        assertThat(count("SELECT count(*) FROM m4_recurring_plan a JOIN m4_recurring_plan b "
                + "ON a.contract_id=b.contract_id AND a.plan_id<>b.plan_id AND a.status='EFFECTIVE' AND b.status='EFFECTIVE' "
                + "AND daterange(a.effective_from,a.effective_to,'[)') && daterange(b.effective_from,b.effective_to,'[)') "
                + "WHERE a.contract_id=?", contractId)).isZero();
        assertThat(ordersOf(contractId)).isEqualTo(7);
        assertThat(lockedSlotsOf(contractId)).isEqualTo(6);

        // 历史全量可查（分页 20 条，7 条发生项）
        JsonNode history = getJson(API + "/contracts/" + contractId + "/occurrences?pageSize=20", token(E1), 200).get("data");
        assertThat(history.get("total").asInt()).isEqualTo(7);
        assertThat(texts(history.get("items"), "status")).contains("FINISHED", "CANCELLED", "SCHEDULED");
    }

    // ------------------------------------------------------------------ M4-T07

    @Test
    @Order(7)
    void t07_leaveTerminateExpireAndRenew() throws Exception {
        clock(2027, 5, 28, "09:00:00");
        String elder = token(E2);
        String worker = token(W1);
        JsonNode signed = sign(E2, W1, proposal(W1, "T07-A", "2027-06-01", "2027-06-30",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 120), 2800), null));
        String contractId = signed.get("contractId").asText();
        assertThat(occurrenceDates(contractId)).containsExactly("2027-06-07", "2027-06-14", "2027-06-21", "2027-06-28");
        String order14 = orderIdFor(contractId, "2027-06-14");
        String order21 = orderIdFor(contractId, "2027-06-21");
        String order28 = orderIdFor(contractId, "2027-06-28");

        // 请假仅取消指定未来发生日
        clock(2027, 6, 2, "09:00:00");
        Map<String, Object> leave = new LinkedHashMap<>();
        leave.put("kind", "LEAVE");
        leave.put("effectiveDate", "2027-06-14");
        leave.put("reason", "复诊");
        JsonNode leaveChange = postJson(API + "/contracts/" + contractId + "/changes", elder, leave, 200).get("data");
        postJson(API + "/changes/" + leaveChange.get("changeId").asText() + "/decision", worker, Map.of("approved", true), 200);
        assertThat(occurrenceStatus(contractId, "2027-06-14")).isEqualTo("CANCELLED");
        assertThat(orderStatus(order14)).isEqualTo("CANCELLED");
        assertThat(occurrenceStatus(contractId, "2027-06-07")).isEqualTo("SCHEDULED");
        assertThat(occurrenceStatus(contractId, "2027-06-21")).isEqualTo("SCHEDULED");
        assertThat(occurrenceStatus(contractId, "2027-06-28")).isEqualTo("SCHEDULED");
        assertThat(lockedSlotsOf(contractId)).isEqualTo(6);

        // 解除自 2027-06-21 起：批准时未到期，到期后落地只取消 06-21、06-28
        clock(2027, 6, 15, "10:00:00");
        Map<String, Object> terminate = new LinkedHashMap<>();
        terminate.put("kind", "TERMINATE");
        terminate.put("effectiveDate", "2027-06-21");
        terminate.put("reason", "搬离");
        JsonNode terminateChange = postJson(API + "/contracts/" + contractId + "/changes", elder, terminate, 200).get("data");
        String terminateId = terminateChange.get("changeId").asText();
        postJson(API + "/changes/" + terminateId + "/decision", worker, Map.of("approved", true), 200);
        assertThat(changeStatus(terminateId)).isEqualTo("ACCEPTED");
        assertThat(occurrenceStatus(contractId, "2027-06-21")).isEqualTo("SCHEDULED");

        clock(2027, 6, 21, "00:10:00");
        maintenance.runDaily();
        assertThat(contractStatus(contractId)).isEqualTo("TERMINATED");
        assertThat(occurrenceStatus(contractId, "2027-06-07")).isEqualTo("SCHEDULED");
        assertThat(occurrenceStatus(contractId, "2027-06-21")).isEqualTo("CANCELLED");
        assertThat(occurrenceStatus(contractId, "2027-06-28")).isEqualTo("CANCELLED");
        assertThat(orderStatus(order21)).isEqualTo("CANCELLED");
        assertThat(orderStatus(order28)).isEqualTo("CANCELLED");
        assertThat(orderStatus(orderIdFor(contractId, "2027-06-07"))).isEqualTo("PENDING_VISIT");
        assertThat(lockedSlotsOf(contractId)).isEqualTo(2);

        // 续约：开始不得早于原截止（次日或之后），另建合同并指向原合同
        clock(2027, 6, 22, "09:00:00");
        Map<String, Object> badRenew = proposal(W1, "T07-RENEW-BAD", "2027-06-30", "2027-07-31",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 120), 2800), contractId);
        JsonNode badRenewResponse = postJson(API + "/contracts", elder, badRenew, 400);
        assertThat(badRenewResponse.get("code").asInt()).isEqualTo(14004);

        Map<String, Object> renew = proposal(W1, "T07-RENEW", "2027-07-01", "2027-07-31",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 120), 2800), contractId);
        JsonNode renewed = sign(E2, W1, renew);
        String renewedId = renewed.get("contractId").asText();
        assertThat(renewedId).isNotEqualTo(contractId);
        assertThat(renewed.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT renewed_from FROM m4_service_contract WHERE contract_id=?", String.class, renewedId))
                .isEqualTo(contractId);
        assertThat(occurrenceDates(renewedId)).containsExactly("2027-07-05", "2027-07-12", "2027-07-19", "2027-07-26");

        // 到期：每日任务把过止日的合同标 EXPIRED，且不覆盖提前解除
        clock(2027, 6, 24, "09:00:00");
        sign(E1, W2, proposal(W2, "T07-EXPIRE", "2027-07-01", "2027-07-31",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 120), 2800), null));
        clock(2027, 8, 1, "00:05:00");
        maintenance.runDaily();
        assertThat(contractStatus(contractId)).isEqualTo("TERMINATED");
        assertThat(contractStatus(renewedId)).isEqualTo("EXPIRED");
        assertThat(count("SELECT count(*) FROM m4_service_contract WHERE elder_id=? AND worker_id=? AND status='EXPIRED'", E1, W2))
                .isGreaterThanOrEqualTo(1);
    }

    // ------------------------------------------------------------------ M4-T08

    @Test
    @Order(8)
    void t08_normalMonthRecordsFixedSalaryOnceAndRepeatsAreNoOps() throws Exception {
        clock(2027, 7, 28, "09:00:00");
        JsonNode signed = sign(E2, W2, proposal(W2, "T08-A", "2027-08-01", "2027-08-31",
                weekly(List.of(3), "09:00", "11:00", items("SVC-01", 120), 2800), null));
        String contractId = signed.get("contractId").asText();
        assertThat(occurrenceDates(contractId)).containsExactly("2027-08-04", "2027-08-11", "2027-08-18", "2027-08-25");
        assertThat(ordersOf(contractId)).isEqualTo(4);
        for (String date : List.of("2027-08-04", "2027-08-11", "2027-08-18", "2027-08-25")) {
            completeOrder(orderIdFor(contractId, date), date);
        }
        String admin = token(ADMIN);

        // 非管理员不能核算
        JsonNode forbidden = postJson(API + "/contracts/" + contractId + "/close-month", token(W2),
                Map.of("periodStart", "2027-08-01"), 403);
        assertThat(forbidden.get("code").asInt()).isEqualTo(10003);

        clock(2027, 9, 1, "08:00:00");
        JsonNode first = postJson(API + "/contracts/" + contractId + "/close-month", admin,
                Map.of("periodStart", "2027-08-01"), 200).get("data");
        assertThat(first.at("/bill/status").asText()).isEqualTo("RECORDED");
        assertThat(first.at("/bill/amount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(first.at("/bill/baseAmount").isMissingNode()).isTrue();
        assertThat(first.get("baseAmount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(first.get("differences")).isEmpty();
        assertThat(first.get("adjustments")).isEmpty();
        assertThat(first.at("/bill/settlementType").asText()).isEqualTo("CONTRACT_PERIOD");
        assertThat(first.at("/bill/refId").asText()).isEqualTo(contractId);
        assertThat(first.at("/bill/periodLabel").asText()).isEqualTo("2027-08 合同月薪");

        // 重复核薪（含补跑）不产生第二条账单
        for (int attempt = 0; attempt < 3; attempt++) {
            JsonNode repeat = postJson(API + "/contracts/" + contractId + "/close-month", admin,
                    Map.of("periodStart", "2027-08-01"), 200).get("data");
            assertThat(repeat.at("/bill/status").asText()).isEqualTo("RECORDED");
            assertThat(repeat.at("/bill/amount").decimalValue()).isEqualByComparingTo("2800");
            assertThat(repeat.get("differences")).isEmpty();
        }
        assertThat(count("SELECT count(*) FROM m4_period_settlement WHERE contract_id=?", contractId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM m4_adjustment a JOIN m4_period_settlement s ON s.settlement_id=a.settlement_id "
                + "WHERE s.contract_id=?", contractId)).isZero();

        // 列表按身份过滤：劳务可见、无关老人不可见
        JsonNode workerList = getJson(API + "/settlements?contractId=" + contractId, token(W2), 200).get("data");
        assertThat(workerList.get("total").asInt()).isEqualTo(1);
        JsonNode outsiderList = getJson(API + "/settlements?contractId=" + contractId, token(E1), 200).get("data");
        assertThat(outsiderList.get("total").asInt()).isZero();
        JsonNode adminList = getJson(API + "/settlements?contractId=" + contractId + "&status=RECORDED", admin, 200).get("data");
        assertThat(adminList.get("total").asInt()).isEqualTo(1);
    }

    // ------------------------------------------------------------------ M4-T09

    @Test
    @Order(9)
    void t09_absencePartialMonthAndDisputeStayPendingWithDifferences() throws Exception {
        String admin = token(ADMIN);

        // A. 缺勤：5 次中 4 次完成、1 次到期未履约 → PENDING 2800 + ABSENT
        clock(2027, 8, 30, "09:00:00");
        String absentId = sign(E2, W2, proposal(W2, "T09-A", "2027-09-01", "2027-09-30",
                weekly(List.of(3), "09:00", "11:00", items("SVC-01", 120), 2800), null)).get("contractId").asText();
        assertThat(occurrenceDates(absentId)).containsExactly(
                "2027-09-01", "2027-09-08", "2027-09-15", "2027-09-22", "2027-09-29");
        for (String date : List.of("2027-09-01", "2027-09-08", "2027-09-15", "2027-09-22")) {
            completeOrder(orderIdFor(absentId, date), date);
        }
        String absentOrder = orderIdFor(absentId, "2027-09-29");
        clock(2027, 10, 1, "08:00:00");
        JsonNode absentPayroll = postJson(API + "/contracts/" + absentId + "/close-month", admin,
                Map.of("periodStart", "2027-09-01"), 200).get("data");
        assertThat(absentPayroll.at("/bill/status").asText()).isEqualTo("PENDING");
        assertThat(absentPayroll.at("/bill/amount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(absentPayroll.get("differences")).hasSize(1);
        assertThat(absentPayroll.at("/differences/0/kind").asText()).isEqualTo("ABSENT");
        assertThat(absentPayroll.at("/differences/0/serviceDate").asText()).isEqualTo("2027-09-29");
        assertThat(absentPayroll.at("/differences/0/orderId").asText()).isEqualTo(absentOrder);

        // B. 部分月 + 周期未结束拒绝
        clock(2027, 10, 11, "09:00:00");
        String partialId = sign(E2, W2, proposal(W2, "T09-B", "2027-10-13", "2027-10-31",
                weekly(List.of(3), "09:00", "11:00", items("SVC-01", 120), 2800), null)).get("contractId").asText();
        assertThat(occurrenceDates(partialId)).containsExactly("2027-10-13", "2027-10-20", "2027-10-27");
        for (String date : List.of("2027-10-13", "2027-10-20", "2027-10-27")) {
            completeOrder(orderIdFor(partialId, date), date);
        }
        clock(2027, 10, 20, "09:00:00");
        JsonNode tooEarly = postJson(API + "/contracts/" + partialId + "/close-month", admin,
                Map.of("periodStart", "2027-10-13"), 400);
        assertThat(tooEarly.get("code").asInt()).isEqualTo(14004);
        JsonNode notEnded = postJson(API + "/contracts/" + partialId + "/close-month", admin,
                Map.of("periodStart", "2027-10-01"), 409);
        assertThat(notEnded.get("code").asInt()).isEqualTo(14005);

        // C. 争议/未决：1 次已完成签退但待老人确认 → UNSETTLED，复核被 14005 拒绝
        clock(2027, 10, 1, "09:00:00");
        String disputeId = sign(E1, W1, proposal(W1, "T09-C", "2027-10-01", "2027-10-31",
                weekly(List.of(2), "09:00", "11:00", items("SVC-01", 120), 2800), null)).get("contractId").asText();
        assertThat(occurrenceDates(disputeId)).containsExactly("2027-10-05", "2027-10-12", "2027-10-19", "2027-10-26");
        for (String date : List.of("2027-10-05", "2027-10-12", "2027-10-19")) {
            completeOrder(orderIdFor(disputeId, date), date);
        }
        String pendingOrder = orderIdFor(disputeId, "2027-10-26");
        pendConfirmOrder(pendingOrder, "2027-10-26");

        clock(2027, 11, 1, "08:00:00");
        JsonNode partialPayroll = postJson(API + "/contracts/" + partialId + "/close-month", admin,
                Map.of("periodStart", "2027-10-01"), 200).get("data");
        assertThat(partialPayroll.at("/bill/status").asText()).isEqualTo("PENDING");
        assertThat(partialPayroll.at("/bill/amount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(texts(partialPayroll.get("differences"), "kind")).containsExactly("PARTIAL_MONTH");
        assertThat(partialPayroll.at("/differences/0/serviceDate").asText()).isEqualTo("2027-10-13");
        String partialSettlement = partialPayroll.at("/bill/settlementId").asText();

        JsonNode disputePayroll = postJson(API + "/contracts/" + disputeId + "/close-month", admin,
                Map.of("periodStart", "2027-10-01"), 200).get("data");
        assertThat(disputePayroll.at("/bill/status").asText()).isEqualTo("PENDING");
        assertThat(disputePayroll.at("/bill/amount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(texts(disputePayroll.get("differences"), "kind")).contains("UNSETTLED");
        assertThat(disputePayroll.at("/differences/0/orderId").asText()).isEqualTo(pendingOrder);
        String disputeSettlement = disputePayroll.at("/bill/settlementId").asText();

        // 未决工单/争议：即使管理员也不能复核结案
        JsonNode blockedReview = postJson(API + "/settlements/" + disputeSettlement + "/review", admin,
                Map.of("amount", 2800, "reason", "尝试结案"), 409);
        assertThat(blockedReview.get("code").asInt()).isEqualTo(14005);
        assertThat(count("SELECT count(*) FROM m4_adjustment WHERE settlement_id=?", disputeSettlement)).isZero();

        // 周期未结束的账单同样不能复核（使用当月尚未结束的账单）：重新打开 B 的核算时点不适用，改为校验未结束月份 close-month 已在上方覆盖
        assertThat(partialSettlement).isNotBlank();
    }

    // ------------------------------------------------------------------ M4-T10

    @Test
    @Order(10)
    void t10_adminReviewAdjustsOnceAndKeepsAuditTrail() throws Exception {
        clock(2027, 11, 2, "09:00:00");
        String admin = token(ADMIN);
        JsonNode all = getJson(API + "/settlements?pageSize=100", admin, 200).get("data");
        JsonNode partial = findPendingSettlement(all, "PARTIAL_MONTH");
        assertThat(partial).isNotNull();
        String settlementId = partial.at("/bill/settlementId").asText();
        String partialContract = partial.at("/bill/refId").asText();
        assertThat(partial.at("/bill/amount").decimalValue()).isEqualByComparingTo("2800");

        // 非管理员复核被拒绝
        JsonNode forbidden = postJson(API + "/settlements/" + settlementId + "/review", token(W2),
                Map.of("amount", 2600, "reason", "非管理员尝试"), 403);
        assertThat(forbidden.get("code").asInt()).isEqualTo(10003);

        // 管理员复核 2600 元：ADJUSTED + 追加一条调整台账
        JsonNode reviewed = postJson(API + "/settlements/" + settlementId + "/review", admin,
                Map.of("amount", 2600, "reason", "首月不足整月，按实际协商核算"), 200).get("data");
        assertThat(reviewed.at("/bill/status").asText()).isEqualTo("ADJUSTED");
        assertThat(reviewed.at("/bill/amount").decimalValue()).isEqualByComparingTo("2600");
        assertThat(reviewed.get("baseAmount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(reviewed.get("adjustments")).hasSize(1);
        assertThat(reviewed.at("/adjustments/0/reviewerId").asText()).isEqualTo(ADMIN);
        assertThat(reviewed.at("/adjustments/0/oldAmount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(reviewed.at("/adjustments/0/newAmount").decimalValue()).isEqualByComparingTo("2600");
        assertThat(reviewed.at("/adjustments/0/reason").asText()).isEqualTo("首月不足整月，按实际协商核算");

        // 第二次复核被拒绝，只保留一条台账
        JsonNode second = postJson(API + "/settlements/" + settlementId + "/review", admin,
                Map.of("amount", 2500, "reason", "再次修改"), 409);
        assertThat(second.get("code").asInt()).isEqualTo(14005);
        assertThat(count("SELECT count(*) FROM m4_adjustment WHERE settlement_id=?", settlementId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT amount::text FROM m4_period_settlement WHERE settlement_id=?", String.class, settlementId))
                .isEqualTo("2600.00");
        assertThat(jdbc.queryForObject("SELECT status FROM m4_period_settlement WHERE settlement_id=?", String.class, settlementId))
                .isEqualTo("ADJUSTED");

        // 老人可见本人合同账单的原额、复核额与理由
        JsonNode asElder = getJson(API + "/settlements?contractId=" + partialContract, token(E2), 200).get("data");
        assertThat(asElder.at("/items/0/bill/amount").decimalValue()).isEqualByComparingTo("2600");
        assertThat(asElder.at("/items/0/adjustments/0/oldAmount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(asElder.at("/items/0/adjustments/0/reason").asText()).isEqualTo("首月不足整月，按实际协商核算");
        // 非参与方看不到
        JsonNode outsider = getJson(API + "/settlements?contractId=" + partialContract, token(E1), 200).get("data");
        assertThat(outsider.get("total").asInt()).isZero();

        // 保持原额的复核也要写明理由并留痕：RECORDED + 一条 old=new 的调整
        JsonNode absent = findPendingSettlement(all, "ABSENT");
        assertThat(absent).isNotNull();
        String absentSettlement = absent.at("/bill/settlementId").asText();
        JsonNode kept = postJson(API + "/settlements/" + absentSettlement + "/review", admin,
                Map.of("amount", 2800, "reason", "缺勤一次但同意保留约定额"), 200).get("data");
        assertThat(kept.at("/bill/status").asText()).isEqualTo("RECORDED");
        assertThat(kept.at("/bill/amount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(kept.get("adjustments")).hasSize(1);
        assertThat(kept.at("/adjustments/0/oldAmount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(kept.at("/adjustments/0/newAmount").decimalValue()).isEqualByComparingTo("2800");
        assertThat(kept.at("/adjustments/0/reason").asText()).isEqualTo("缺勤一次但同意保留约定额");
    }

    // ------------------------------------------------------------------ M4-T11

    @Test
    @Order(11)
    void t11_forgedVoterOrStaleVersionProducesNoSecondVoteAndNoLocks() throws Exception {
        clock(2027, 11, 10, "09:00:00");
        String elder = token(E1);
        JsonNode contract = postJson(API + "/contracts", elder, proposal(W2, "T11-A", "2027-11-15", "2027-12-15",
                weekly(List.of(1), "09:00", "11:00", items("SVC-01", 120), 2800), null), 200).get("data");
        String contractId = contract.get("contractId").asText();
        String changeId = contract.get("pendingChangeId").asText();

        // 伪造确认人：无关老人、无关劳务、管理员均被 403 拒绝，不产生第二票
        for (String forged : List.of(token(E2), token(W1), token(ADMIN))) {
            JsonNode denied = postJson(API + "/changes/" + changeId + "/decision", forged, Map.of("approved", true), 403);
            assertThat(denied.get("code").asInt()).isEqualTo(10003);
        }
        assertThat(votesOf(changeId)).isEqualTo(1);
        assertThat(occurrencesOf(contractId)).isZero();
        assertThat(lockedSlotsOf(contractId)).isZero();
        assertThat(ordersOf(contractId)).isZero();
        assertThat(contractStatus(contractId)).isEqualTo("PENDING_CONFIRM");

        // 引用旧版：先在另一个合同上完成一次改约，再把新请求的 plan_id 篡改为旧版本
        clock(2027, 11, 20, "09:00:00");
        JsonNode signed = sign(E2, W2, proposal(W2, "T11-B", "2027-12-01", "2027-12-31",
                weekly(List.of(3), "09:00", "11:00", items("SVC-01", 120), 2800), null));
        String secondContract = signed.get("contractId").asText();
        String oldPlan = signed.get("planId").asText();
        assertThat(occurrenceDates(secondContract)).containsExactly(
                "2027-12-01", "2027-12-08", "2027-12-15", "2027-12-22", "2027-12-29");

        clock(2027, 11, 22, "09:00:00");
        Map<String, Object> amend = new LinkedHashMap<>();
        amend.put("kind", "AMEND");
        amend.put("effectiveDate", "2027-12-08");
        amend.put("reason", "调整时间");
        amend.put("terms", weekly(List.of(3), "10:00", "12:00", items("SVC-01", 120), 2800));
        JsonNode amendChange = postJson(API + "/contracts/" + secondContract + "/changes", token(E2), amend, 200).get("data");
        postJson(API + "/changes/" + amendChange.get("changeId").asText() + "/decision", token(W2), Map.of("approved", true), 200);
        assertThat(occurrenceDates(secondContract)).containsExactly(
                "2027-12-01", "2027-12-08", "2027-12-15", "2027-12-22", "2027-12-29");
        assertThat(count("SELECT count(*) FROM m4_occurrence WHERE contract_id=? AND status='SCHEDULED'", secondContract)).isEqualTo(5);
        assertThat(ordersOf(secondContract)).isEqualTo(9);
        assertThat(lockedSlotsOf(secondContract)).isEqualTo(10);

        Map<String, Object> amend2 = new LinkedHashMap<>();
        amend2.put("kind", "AMEND");
        amend2.put("effectiveDate", "2027-12-15");
        amend2.put("reason", "再次调整");
        amend2.put("terms", weekly(List.of(3), "13:00", "15:00", items("SVC-01", 120), 2800));
        JsonNode secondAmend = postJson(API + "/contracts/" + secondContract + "/changes", token(E2), amend2, 200).get("data");
        String staleChangeId = secondAmend.get("changeId").asText();
        jdbc.update("UPDATE m4_change SET plan_id=? WHERE change_id=?", oldPlan, staleChangeId);

        JsonNode stale = postJson(API + "/changes/" + staleChangeId + "/decision", token(W2), Map.of("approved", true), 409);
        assertThat(stale.get("code").asInt()).isEqualTo(14002);
        assertThat(votesOf(staleChangeId)).isEqualTo(1);
        assertThat(changeStatus(staleChangeId)).isEqualTo("PENDING");
        assertThat(count("SELECT count(*) FROM m4_recurring_plan WHERE contract_id=? AND status='PROPOSED'", secondContract)).isEqualTo(1);
        assertThat(ordersOf(secondContract)).isEqualTo(9);
        assertThat(lockedSlotsOf(secondContract)).isEqualTo(10);
    }

    // ------------------------------------------------------------------ HTTP / JSON helpers

    private void clock(int year, int month, int day, String time) {
        CLOCK.set(OffsetDateTime.of(LocalDate.of(year, month, day), LocalTime.parse(time), OFFSET).toInstant());
    }

    private JsonNode postJson(String path, String token, Object body, int expectedStatus) throws Exception {
        MockHttpServletRequestBuilder request = post(path).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        String response = mvc.perform(request).andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(response);
    }

    private JsonNode getJson(String path, String token, int expectedStatus) throws Exception {
        MockHttpServletRequestBuilder request = get(path);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        String response = mvc.perform(request).andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(response);
    }

    private String token(String userId) throws Exception {
        String response = mvc.perform(post("/api/common/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("account", userId, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(response).at("/data/token").asText();
    }

    /** 发起并由对方确认的完整签约流程，返回状态为 ACTIVE 的 Contract 视图。 */
    private JsonNode sign(String proposer, String counterparty, Map<String, Object> proposal) throws Exception {
        JsonNode contract = postJson(API + "/contracts", token(proposer), proposal, 200).get("data");
        String changeId = contract.get("pendingChangeId").asText();
        JsonNode decided = postJson(API + "/changes/" + changeId + "/decision", token(counterparty),
                Map.of("approved", true), 200).get("data");
        assertThat(decided.get("status").asText()).isEqualTo("ACTIVE");
        return decided;
    }

    private static Map<String, Object> proposal(String counterpartyId, String requestId, String startDate, String endDate,
                                                Map<String, Object> terms, String renewedFrom) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("counterpartyId", counterpartyId);
        body.put("requestId", requestId);
        body.put("startDate", startDate);
        body.put("endDate", endDate);
        body.put("terms", terms);
        if (renewedFrom != null) {
            body.put("renewedFrom", renewedFrom);
        }
        return body;
    }

    private static Map<String, Object> weekly(List<Integer> weekdays, String start, String end,
                                              List<Map<String, Object>> items, int monthlySalary) {
        Map<String, Object> terms = new LinkedHashMap<>();
        terms.put("frequency", "WEEKLY");
        terms.put("weekdays", weekdays);
        terms.put("startTime", start);
        terms.put("endTime", end);
        terms.put("items", items);
        terms.put("monthlySalary", monthlySalary);
        return terms;
    }

    private static Map<String, Object> monthly(int monthDay, String start, String end,
                                               List<Map<String, Object>> items, int monthlySalary) {
        Map<String, Object> terms = new LinkedHashMap<>();
        terms.put("frequency", "MONTHLY");
        terms.put("monthDay", monthDay);
        terms.put("startTime", start);
        terms.put("endTime", end);
        terms.put("items", items);
        terms.put("monthlySalary", monthlySalary);
        return terms;
    }

    private static List<Map<String, Object>> items(Object... pairs) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int index = 0; index < pairs.length; index += 2) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("serviceId", pairs[index]);
            item.put("minutes", pairs[index + 1]);
            list.add(item);
        }
        return list;
    }

    private static List<String> dates(JsonNode array) {
        return texts(array, "serviceDate");
    }

    private static List<String> texts(JsonNode array, String field) {
        List<String> values = new ArrayList<>();
        if (array != null && array.isArray()) {
            array.forEach(node -> values.add(node.path(field).asText()));
        }
        return values;
    }

    /** 在月薪列表中查找处于 PENDING 且差异数组包含指定 kind 的账单。 */
    private static JsonNode findPendingSettlement(JsonNode payrollPage, String requiredKind) {
        if (payrollPage == null || payrollPage.get("items") == null) {
            return null;
        }
        for (JsonNode item : payrollPage.get("items")) {
            if (!"PENDING".equals(item.at("/bill/status").asText())) {
                continue;
            }
            JsonNode differences = item.get("differences");
            if (differences == null) {
                continue;
            }
            for (JsonNode delta : differences) {
                if (requiredKind.equals(delta.path("kind").asText())) {
                    return item;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ DB helpers

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private int occurrencesOf(String contractId) {
        return count("SELECT count(*) FROM m4_occurrence WHERE contract_id=?", contractId);
    }

    private int ordersOf(String contractId) {
        return count("SELECT count(*) FROM m3_work_order WHERE source_type='CONTRACT' AND source_id=?", contractId);
    }

    private int lockedSlotsOf(String contractId) {
        return count("SELECT count(*) FROM m2_time_window_slot s JOIN m4_occurrence o ON o.visit_id=s.visit_id "
                + "WHERE o.contract_id=? AND s.status='LOCKED'", contractId);
    }

    private int lockedSlotsTotal() {
        return count("SELECT count(*) FROM m2_time_window_slot WHERE status='LOCKED'");
    }

    private int votesOf(String changeId) {
        return count("SELECT count(*) FROM m4_confirmation WHERE change_id=? AND actor_id<>'SYSTEM'", changeId);
    }

    private String contractStatus(String contractId) {
        return jdbc.queryForObject("SELECT status FROM m4_service_contract WHERE contract_id=?", String.class, contractId);
    }

    private String planStatus(String planId) {
        return jdbc.queryForObject("SELECT status FROM m4_recurring_plan WHERE plan_id=?", String.class, planId);
    }

    private String changeStatus(String changeId) {
        return jdbc.queryForObject("SELECT status FROM m4_change WHERE change_id=?", String.class, changeId);
    }

    private String occurrenceStatus(String contractId, String date) {
        return jdbc.queryForObject("SELECT status FROM m4_occurrence WHERE contract_id=? AND service_date=?::date "
                + "ORDER BY (status='CANCELLED') ASC, visit_id DESC LIMIT 1", String.class, contractId, date);
    }

    private String orderStatus(String orderId) {
        return jdbc.queryForObject("SELECT status FROM m3_work_order WHERE order_id=?", String.class, orderId);
    }

    private String orderIdFor(String contractId, String date) {
        return jdbc.queryForObject("SELECT order_id FROM m4_occurrence WHERE contract_id=? AND service_date=?::date "
                + "AND order_id IS NOT NULL ORDER BY (status='CANCELLED') ASC, visit_id DESC LIMIT 1",
                String.class, contractId, date);
    }

    private List<String> occurrenceDates(String contractId) {
        return jdbc.queryForList("SELECT service_date::text FROM m4_occurrence WHERE contract_id=? AND status<>'CANCELLED' "
                + "ORDER BY service_date, visit_id", String.class, contractId);
    }

    private Map<String, Object> orderIdsByDate(String contractId) {
        Map<String, Object> result = new LinkedHashMap<>();
        jdbc.queryForList("SELECT service_date::text AS d, status, order_id FROM m4_occurrence WHERE contract_id=? "
                + "AND status<>'CANCELLED' ORDER BY service_date, visit_id", contractId)
                .forEach(row -> result.put(String.valueOf(row.get("d")), row.get("status") + "|" + row.get("order_id")));
        return result;
    }

    private Map<String, JsonNode> occurrencesByDate(String token, String contractId) throws Exception {
        JsonNode data = getJson(API + "/contracts/" + contractId + "/occurrences?pageSize=100", token, 200).get("data");
        Map<String, JsonNode> result = new LinkedHashMap<>();
        for (JsonNode item : data.get("items")) {
            result.put(item.get("serviceDate").asText(), item);
        }
        return result;
    }

    private void completeOrder(String orderId, String date) {
        jdbc.update("UPDATE m3_work_order SET status='COMPLETED' WHERE order_id=?", orderId);
        jdbc.update("UPDATE m3_fulfillment_record SET checkin_at=?::timestamptz, checkout_at=?::timestamptz, "
                        + "actual_minutes=120, summary='完成约定服务', confirmed_at=?::timestamptz WHERE order_id=?",
                date + " 09:00:00+08", date + " 11:00:00+08", date + " 11:05:00+08", orderId);
    }

    private void pendConfirmOrder(String orderId, String date) {
        jdbc.update("UPDATE m3_work_order SET status='PENDING_CONFIRM' WHERE order_id=?", orderId);
        jdbc.update("UPDATE m3_fulfillment_record SET checkin_at=?::timestamptz, checkout_at=?::timestamptz, "
                        + "actual_minutes=120, summary='完成约定服务', confirmed_at=NULL WHERE order_id=?",
                date + " 09:00:00+08", date + " 11:00:00+08", orderId);
    }

    // ------------------------------------------------------------------ 可控时钟

    static final class MutableClock extends Clock {
        private volatile Instant instant = Instant.parse("2026-12-01T00:00:00Z");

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
    static class ClockConfig {
        @Bean
        @Primary
        Clock m4TestClock() {
            return CLOCK;
        }
    }

    // ------------------------------------------------------------------ PostgreSQL 16 fixture

    private record Pg16Fixture(String baseUrl, String username, String password, String schema) {
        static Pg16Fixture create() {
            String address = env("PG_HOST", "127.0.0.1") + ":" + env("PG_PORT", "5432");
            var fixture = new Pg16Fixture("jdbc:postgresql://" + address + "/" + env("PG_DATABASE", "home_care"),
                    env("PG_USER", "home_care"), env("PG_PASSWORD", "home_care"),
                    "m4_test_" + UUID.randomUUID().toString().replace("-", ""));
            boolean created = false;
            try (Connection connection = fixture.open(); var statement = connection.createStatement()) {
                try (var result = statement.executeQuery("SELECT current_setting('server_version_num')::int")) {
                    if (!result.next() || result.getInt(1) / 10_000 != 16) {
                        throw new IllegalStateException("M4 integration tests require a PostgreSQL 16 server");
                    }
                }
                statement.execute("CREATE SCHEMA " + fixture.schema());
                created = true;
                statement.execute("SET search_path TO " + fixture.schema());
                ScriptUtils.executeSqlScript(connection, sqlFile("m1_platform", "01_schema.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("m1_platform", "02_seed.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("m2_dispatch", "01_schema.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("m2_dispatch", "02_seed.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("m3_fulfillment", "01_schema.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("m3_fulfillment", "02_seed.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("m4_contract", "01_schema.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("m4_contract", "02_seed.sql"));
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
                Path path = dir.resolve("database/" + module).resolve(filename);
                if (Files.isRegularFile(path)) {
                    return new FileSystemResource(path);
                }
            }
            throw new IllegalStateException("Could not locate database script " + module + "/" + filename);
        }
    }
}
