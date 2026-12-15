package com.homecare.m1;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.homecare.core.HomeCareApplication;
import com.homecare.core.api.BusinessException;
import com.homecare.core.auth.AuthContext;
import com.homecare.core.auth.RoleCode;
import com.homecare.core.contract.M1PlatformFacade;
import com.homecare.core.contract.UserSummaryDto;
import com.homecare.core.spi.HomeCareModuleDescriptor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;
import org.springframework.test.context.transaction.TransactionalTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = {HomeCareApplication.class, M1PlatformIntegrationTest.ProbeModule.class})
@AutoConfigureMockMvc
@Transactional
@DirtiesContext
@TestExecutionListeners({DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class, TransactionalTestExecutionListener.class})
class M1PlatformIntegrationTest {
    private static final String ELDER = "U-ELDER-01";
    private static final String WORKER = "U-WORKER-01";
    private static final String ADMIN = "U-ADMIN-01";
    private static final String PASSWORD = "HomeCare@2026";
    private static final String SERVICES = "/api/m1/services";
    private static final String USERS = "/api/m1/users";
    private static final String WORKERS = "/api/m1/workers";
    private static final String AUTH = "/api/common/auth";
    private static final String OVERVIEW = "/api/m1/admin/overview";

    private static Pg16Fixture fixture;

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private M1PlatformFacade platform;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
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

    @Test
    void databaseHealthAndAutomaticModuleDiscovery() throws Exception {
        mvc.perform(get("/api/common/health").header("X-Trace-Id", "m1-pg16-test"))
                .andExpect(status().isOk()).andExpect(header().string("X-Trace-Id", "m1-pg16-test"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value("m1-pg16-test"))
                .andExpect(jsonPath("$.timestamp").value(org.hamcrest.Matchers.endsWith("+08:00")))
                .andExpect(jsonPath("$.data.application").value("UP"))
                .andExpect(jsonPath("$.data.database").value("UP"));

        mvc.perform(get("/api/common/modules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id=='m1_platform')].mode", contains("LIVE")))
                .andExpect(jsonPath("$.data[?(@.id=='m1_platform')].apiPrefix", contains("/api/m1")))
                .andExpect(jsonPath("$.data[*].id", hasItem("m1_test_probe")));

        mvc.perform(options(SERVICES).header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "Authorization,X-Trace-Id"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin",
                        "http://localhost:5173"));
    }

    @Test
    void bcryptLoginByIdentifierAndPhoneReturnsLiveProfiles() throws Exception {
        String elderToken = login(Map.of("account", ELDER, "password", PASSWORD))
                .andExpect(jsonPath("$.data.user.age").value(74))
                .andExpect(jsonPath("$.data.user.role").value("ELDER"))
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.permissions", hasItem("m2:reservation:create")))
                .andExpect(jsonPath("$.data.expiresAt").value(org.hamcrest.Matchers.endsWith("+08:00")))
                .andReturn().getResponse().getContentAsString();
        String token = json.readTree(elderToken).at("/data/token").asText();
        request(get(AUTH + "/me"), token).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.userId").value(ELDER));

        login(Map.of("account", "136-1122-3001", "password", PASSWORD))
                .andExpect(jsonPath("$.data.user.skills", contains("SVC-01", "SVC-02", "SVC-03")))
                .andExpect(jsonPath("$.data.permissions", hasItem("m2:availability:write")));
        login(Map.of("userId", ADMIN, "password", PASSWORD))
                .andExpect(jsonPath("$.data.permissions", hasItem("m1:service:write")));
        login(Map.of("phone", "136-1122-3002", "password", PASSWORD))
                .andExpect(jsonPath("$.data.user.userId").value("U-WORKER-02"));

        request(post(AUTH + "/logout"), token).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.loggedOut").value(true));
        assertThat(AuthContext.currentUser()).isEmpty();
    }

    @Test
    void rejectsBadCredentialsAndIllegalTokensAndMasksDemoAccounts() throws Exception {
        error(body(post(AUTH + "/login"), Map.of("account", ELDER, "password", "bad-password")), null, 401, 11001);
        error(body(post(AUTH + "/login"), Map.of("account", "UNKNOWN", "password", PASSWORD)), null, 401, 11001);
        error(get(AUTH + "/me"), null, 401, 10002);
        error(get(AUTH + "/me"), "forged.token.signature", 401, 10002);
        error(post(AUTH + "/logout"), null, 401, 10002);
        error(get(SERVICES), null, 401, 10002);
        error(get(USERS + "/" + ELDER), null, 401, 10002);
        error(get(SERVICES + "/SVC-01/workers"), null, 401, 10002);
        error(get(WORKERS + "/" + WORKER + "/skills"), null, 401, 10002);
        error(get("/api/m1/unknown"), null, 404, 10004);
        request(get(AUTH + "/demo-accounts"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(6))
                .andExpect(jsonPath("$.data[*].phone", hasItem("138-****-2041")))
                .andExpect(jsonPath("$.data[*].phone", org.hamcrest.Matchers.not(hasItem("138-0010-2041"))))
                .andExpect(jsonPath("$.data[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data[0].address").doesNotExist());
    }

    @Test
    void rejectsEveryM1RoleAndOwnershipBoundary() throws Exception {
        String elder = token(ELDER);
        String worker = token(WORKER);
        var input = service("日常协助", "越权测试", 45, 35);
        for (String nonAdmin : List.of(elder, worker)) {
            error(body(post(SERVICES), input), nonAdmin, 403, 10003);
            error(body(put(SERVICES + "/SVC-01"), input), nonAdmin, 403, 10003);
            error(body(patch(SERVICES + "/SVC-01/status"), Map.of("isActive", false)), nonAdmin, 403, 10003);
            error(get(USERS), nonAdmin, 403, 10003);
            error(body(patch(USERS + "/" + ELDER + "/status"), Map.of("status", "PAUSED")), nonAdmin, 403, 10003);
            error(get(OVERVIEW), nonAdmin, 403, 10003);
        }

        error(get(USERS + "/" + WORKER), elder, 403, 10003);
        error(get(USERS + "/" + ELDER), worker, 403, 10003);
        error(get(WORKERS + "/" + WORKER + "/skills"), elder, 403, 10003);
        error(get(WORKERS + "/U-WORKER-02/skills"), worker, 403, 10003);
        error(body(put(WORKERS + "/" + WORKER + "/skills"), Map.of("serviceIds", List.of("SVC-01"))),
                elder, 403, 10003);
        error(body(put(WORKERS + "/U-WORKER-02/skills"), Map.of("serviceIds", List.of("SVC-01"))),
                worker, 403, 10003);
    }

    @Test
    void adminCreatesEditsAndChangesVisibilityWithHistoricalRead() throws Exception {
        String admin = token(ADMIN);
        String elder = token(ELDER);
        JsonNode created = json.readTree(request(body(post(SERVICES), service("日常协助", "社区协助测试", 30, 24)), admin)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.isActive").value(true))
                .andReturn().getResponse().getContentAsString());
        String id = created.at("/data/serviceId").asText();
        assertThat(id).matches("SVC-[0-9]+").isNotIn("SVC-01", "SVC-02", "SVC-03", "SVC-04", "SVC-05");

        request(body(patch(SERVICES + "/" + id + "/status"), Map.of("isActive", false)), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.isActive").value(false));
        request(body(put(SERVICES + "/" + id), service("日常协助", "更新的社区协助测试", 45, 32)), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.isActive").value(false))
                .andExpect(jsonPath("$.data.defaultDurationMin").value(45));

        request(get(SERVICES).param("isActive", "false"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(5))
                .andExpect(jsonPath("$.data.items[*].serviceId", org.hamcrest.Matchers.not(hasItem(id))));
        request(get(SERVICES + "/" + id), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.isActive").value(false));
        request(get(SERVICES).param("category", "日常协助").param("isActive", "false").param("keyword", "社区协助"), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].serviceId").value(id));
        request(body(patch(SERVICES + "/" + id + "/status"), Map.of("isActive", true)), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.isActive").value(true));
        request(get(SERVICES).param("page", "2").param("pageSize", "2"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(6))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.page").value(2));

        error(get(SERVICES + "/SVC-UNKNOWN"), elder, 404, 11004);
        error(get(SERVICES).param("pageSize", "0"), elder, 400, 10001);
        error(body(post(SERVICES), service("未知分类", "校验", 30, 20)), admin, 400, 10001);
        error(body(post(SERVICES), service("居家做饭", "校验", 0, 20)), admin, 400, 10001);
        error(body(post(SERVICES), service("居家做饭", "校验", 30, -1)), admin, 400, 10001);
    }

    @Test
    void profileEditsAndSuspensionAreReflectedByPreviouslyIssuedTokens() throws Exception {
        String admin = token(ADMIN);
        String elder = token(ELDER);
        String worker = token(WORKER);
        request(body(put(USERS + "/me/profile"), Map.of("age", 75, "address", "测试住址",
                        "emergencyNote", "测试备注")), elder)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.age").value(75));
        request(body(put(USERS + "/me/profile"), Map.of("availableSummary", "下午可接单")), worker)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.rating").value(4.9));
        request(get(AUTH + "/me"), worker).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.availableSummary").value("下午可接单"));
        error(body(put(USERS + "/me/profile"), Map.of("address", "角色不适用")), worker, 400, 11006);
        error(body(put(USERS + "/me/profile"), Map.of("age", 75)), admin, 400, 11006);
        error(body(patch(USERS + "/" + ADMIN + "/status"), Map.of("status", "PAUSED")), admin, 400, 11008);
        error(get(USERS + "/U-UNKNOWN"), admin, 404, 11002);

        request(body(patch(USERS + "/" + WORKER + "/status"), Map.of("status", "PAUSED")), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAUSED"));
        request(get(AUTH + "/me"), worker).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.status").value("PAUSED"));
        request(get(USERS).param("role", "WORKER").param("status", "PAUSED"), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        error(body(put(USERS + "/me/profile"), Map.of("availableSummary", "仍应拒绝")), worker, 403, 10005);
        error(body(put(WORKERS + "/" + WORKER + "/skills"), Map.of("serviceIds", List.of())), worker, 403, 10005);
        request(get(SERVICES + "/SVC-01/workers"), elder).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].userId", contains("U-WORKER-02")));
        request(get(OVERVIEW), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.users.WORKER.paused").value(1))
                .andExpect(jsonPath("$.data.services.active").value(5))
                .andExpect(jsonPath("$.data.skills.totalMappings").value(9))
                .andExpect(jsonPath("$.data.modules[*].id", hasItem("m1_platform")));

        jdbc.update("UPDATE m1_user SET status = 'PAUSED' WHERE user_id = ?", ADMIN);
        error(body(post(SERVICES), service("日常协助", "暂停校验", 30, 20)), admin, 403, 10005);
        jdbc.update("UPDATE m1_user SET role = 'ELDER' WHERE user_id = ?", ADMIN);
        error(get(AUTH + "/me"), admin, 401, 10002);
    }

    @Test
    void skillReplacementRejectsUnknownIdsAndIsAvailableThroughPublicFacade() throws Exception {
        String worker = token(WORKER);
        String admin = token(ADMIN);
        String path = WORKERS + "/" + WORKER + "/skills";
        request(get(path), worker).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serviceIds", contains("SVC-01", "SVC-02", "SVC-03")));

        request(body(put(path), Map.of("serviceIds", List.of("SVC-04", "SVC-01", "SVC-04"))), worker)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.serviceIds", contains("SVC-01", "SVC-04")))
                .andExpect(jsonPath("$.data.serviceItems[1].serviceId").value("SVC-04"));
        error(body(put(path), Map.of("serviceIds", List.of("SVC-05", "SVC-NOPE"))), admin, 400, 11007);
        assertThat(platform.listWorkerSkillIds(WORKER)).containsExactly("SVC-01", "SVC-04");

        assertThat(platform.findUserById("UNKNOWN")).isEmpty();
        assertThat(platform.requireUserWithRole(ELDER, RoleCode.ELDER).userId()).isEqualTo(ELDER);
        assertThatThrownBy(() -> platform.requireUserWithRole(ELDER, RoleCode.WORKER))
                .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.code()).isEqualTo(11006));
        assertThat(platform.findServiceById("SVC-01")).isPresent();
        assertThat(platform.listActiveServices("保洁整理")).hasSize(2);
        assertThat(platform.listActiveWorkersByServiceId("SVC-04")).extracting(UserSummaryDto::userId)
                .containsExactly(WORKER, "U-WORKER-02", "U-WORKER-03");

        request(body(put(path), Map.of("serviceIds", List.of())), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serviceIds").isEmpty());
        assertThat(platform.listWorkerSkillIds(WORKER)).isEmpty();
    }

    private ResultActions login(Map<String, String> input) throws Exception {
        return request(body(post(AUTH + "/login"), input), null).andExpect(status().isOk());
    }

    private String token(String id) throws Exception {
        String response = login(Map.of("account", id, "password", PASSWORD))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).at("/data/token").asText();
    }

    private ResultActions request(MockHttpServletRequestBuilder request, String token) throws Exception {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request);
    }

    private void error(MockHttpServletRequestBuilder request, String token, int http, int code) throws Exception {
        request(request, token).andExpect(status().is(http)).andExpect(jsonPath("$.code").value(code))
                .andExpect(header().exists("X-Trace-Id"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
        assertThat(AuthContext.currentUser()).isEmpty();
    }

    private MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request, Object input) throws Exception {
        return request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(input));
    }

    private static Map<String, Object> service(String category, String name, int minutes, int rate) {
        return Map.of("category", category, "name", name, "defaultDurationMin", minutes, "hourlyRate", rate,
                "description", "集成测试服务描述");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeModule {
        @Bean
        HomeCareModuleDescriptor testDescriptor() {
            return new HomeCareModuleDescriptor() {
                public String id() { return "m1_test_probe"; }
                public String name() { return "装配测试"; }
                public String owner() { return "测试"; }
                public String branch() { return "test"; }
                public String apiPrefix() { return "/api/m1-probe"; }
                public String mode() { return "LIVE"; }
                public String summary() { return "SPI 自动发现测试"; }
            };
        }
    }

    private record Pg16Fixture(String baseUrl, String username, String password, String schema) {
        static Pg16Fixture create() {
            String address = env("PG_HOST", "127.0.0.1") + ":" + env("PG_PORT", "5432");
            var fixture = new Pg16Fixture("jdbc:postgresql://" + address + "/" + env("PG_DATABASE", "home_care"),
                    env("PG_USER", "home_care"), env("PG_PASSWORD", "home_care"),
                    "m1_test_" + UUID.randomUUID().toString().replace("-", ""));
            boolean created = false;
            try (Connection connection = fixture.open(); var statement = connection.createStatement()) {
                try (var result = statement.executeQuery("SELECT current_setting('server_version_num')::int")) {
                    if (!result.next() || result.getInt(1) / 10_000 != 16) {
                        throw new IllegalStateException("M1 integration tests require a PostgreSQL 16 server");
                    }
                }
                statement.execute("CREATE SCHEMA " + fixture.schema());
                created = true;
                statement.execute("SET search_path TO " + fixture.schema());
                ScriptUtils.executeSqlScript(connection, sqlFile("01_schema.sql"));
                ScriptUtils.executeSqlScript(connection, sqlFile("02_seed.sql"));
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

        private static FileSystemResource sqlFile(String filename) {
            for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
                Path path = dir.resolve("database/m1_platform").resolve(filename);
                if (Files.isRegularFile(path)) {
                    return new FileSystemResource(path);
                }
            }
            throw new IllegalStateException("Could not locate M1 database script " + filename);
        }
    }
}
