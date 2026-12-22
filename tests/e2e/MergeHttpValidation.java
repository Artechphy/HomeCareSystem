package integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.homecare.HomeCareApplication;
import com.homecare.contract.visit.*;
import com.homecare.service.dispatch.OnceBillingScheduler;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.Map;

/** Runs real HTTP against an isolated, seeded PG16 database. Only the M3 clock is replaced. */
public final class MergeHttpValidation {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDate DATE = LocalDate.of(2027, 2, 8);
    private static final MutableClock CLOCK = new MutableClock();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static String base;
    private static JdbcTemplate db;

    @Configuration(proxyBeanMethods = false)
    static class TestClockConfig {
        @Bean @Primary Clock acceptanceClock() { return CLOCK; }
    }

    static class MutableClock extends Clock {
        private Instant now;
        void set(LocalDate date, int hour) { now = date.atTime(hour, 0).atZone(ZONE).toInstant(); }
        public ZoneId getZone() { return ZONE; }
        public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        public Instant instant() { return now; }
    }

    static void check(boolean value, String description) {
        if (!value) throw new AssertionError(description);
        System.out.println("PASS " + description);
    }

    static JsonNode call(String method, String path, String token, Object payload, boolean ok) throws Exception {
        return call(method, path, token, payload, ok, 0, 0);
    }

    static JsonNode call(String method, String path, String token, Object payload, boolean ok,
                         int expectedStatus, int expectedCode) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", "application/json");
        if (token != null) request.header("Authorization", "Bearer " + token);
        request.method(method, payload == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload)));
        var response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
        var json = JSON.readTree(response.body());
        int code = json.path("code").asInt(-1);
        // Avoid putting tokens, service codes or user profiles in the log.
        System.out.printf("%s %s HTTP %d code=%d traceId=%s%n", method, path, response.statusCode(), code,
                json.path("traceId").asText());
        if (ok ? !(response.statusCode() >= 200 && response.statusCode() < 300 && code == 0)
                : !(response.statusCode() >= 400 && response.statusCode() < 500 && code > 0))
            throw new AssertionError("Unexpected HTTP result for " + path + ": " + json.path("message").asText());
        if (expectedStatus != 0 && (response.statusCode() != expectedStatus || code != expectedCode))
            throw new AssertionError("Unexpected rejection status/code for " + path);
        return json.path("data");
    }

    static JsonNode post(String path, String token, Object payload) throws Exception {
        return call("POST", path, token, payload, true);
    }

    static String login(String user) throws Exception {
        return post("/api/common/auth/login", null, Map.of("account", user,
                "password", System.getenv("HC_ACCEPTANCE_PASSWORD"))).path("token").asText();
    }

    static void availability(String worker, String id, LocalDate date) throws Exception {
        post("/api/m2/availability", worker, Map.of("availabilityId", id, "serviceDate", date.toString(),
                "startTime", "08:00", "endTime", "18:00"));
    }

    static Map<String, Object> request(LocalDate date, String id, boolean twoServices) {
        var items = new java.util.ArrayList<Map<String,Object>>();
        items.add(Map.of("serviceId", "SVC-01", "minutes", twoServices ? 80 : 60, "hourlyRate", 45));
        if (twoServices) items.add(Map.of("serviceId", "SVC-02", "minutes", 40, "hourlyRate", 40));
        return Map.of("requestId", id, "serviceDate", date.toString(), "startTime", "09:00",
                "endTime", twoServices ? "11:00" : "10:00", "items", items);
    }

    static int count(String sql, Object... args) { return db.queryForObject(sql, Integer.class, args); }

    public static void main(String[] args) throws Exception {
        if (!System.getenv().getOrDefault("PG_DATABASE", "").matches("hcmerge(_[a-z0-9]+)?") || !"127.0.0.1".equals(System.getenv("PG_HOST")) || System.getenv("HC_ACCEPTANCE_PASSWORD") == null)
            throw new IllegalArgumentException("Requires dedicated hcmerge database and synthetic acceptance password");
        CLOCK.set(DATE, 9);
        try (var context = new SpringApplicationBuilder(HomeCareApplication.class, TestClockConfig.class)
                .properties("server.address=127.0.0.1", "server.port=0",
                    "homecare.m3.scheduler-enabled=false", "homecare.m2.billing-scan-ms=3600000").run("--server.port=0", "--server.address=127.0.0.1")) {
            base = "http://127.0.0.1:" + ((ServletWebServerApplicationContext)context).getWebServer().getPort();
            db = context.getBean(JdbcTemplate.class);
            for (Class<?> type : new Class<?>[]{ReservationFacade.class, TimeResourceFacade.class,
                    WorkOrderFacade.class, FulfillmentFacade.class}) {
                var beans = context.getBeansOfType(type);
                check(beans.size() == 1, "single " + type.getSimpleName() + " " + beans.keySet());
                var implementation = beans.values().iterator().next().getClass().getName();
                if (type == WorkOrderFacade.class || type == FulfillmentFacade.class)
                    check(implementation.contains("com.homecare.service.fulfillment"), "real M3 " + type.getSimpleName());
                else
                    check((implementation.contains("com.homecare.service.dispatch") || implementation.contains("com.homecare.config.dispatch")), "real M2 " + type.getSimpleName());
            }
            check(context.getBean(ContractFacade.class).occurrence("UNKNOWN").isEmpty(), "absent M4 source rejected");
            String elder = login("U-ELDER-01"), other = login("U-ELDER-02");
            String w1 = login("U-WORKER-01"), w2 = login("U-WORKER-02"), admin = login("U-ADMIN-01");
            var modules = call("GET", "/api/common/modules", elder, null, true);
            for (String id : java.util.List.of("m1_platform", "m2_dispatch", "m3_fulfillment")) {
                boolean mounted = false;
                for (JsonNode module : modules) {
                    if (id.equals(module.path("id").asText()) && "LIVE".equals(module.path("mode").asText())) mounted = true;
                }
                check(mounted, "LIVE module " + id);
            }

            String mode = args.length == 0 ? "all" : args[0];
            if (!java.util.Set.of("E1", "E4", "E7", "all").contains(mode))
                throw new IllegalArgumentException("Supported scenarios: E1, E4, E7, all");
            if (!mode.equals("E4")) {
                availability(w1, "MERGE-AV1", DATE);
                var e1 = request(DATE, "MERGE-E1", true);
                var response = post("/api/m2/reservations", elder, e1);
                String order = response.path("orderId").asText();
                String reservation = response.path("reservationId").asText();
                check("MATCHED".equals(response.path("status").asText()), "E1 matched");
                String assignment = db.queryForObject("select assignment_id from m2_assignment where order_id=?", String.class, order);
                check(count("select count(*) from m3_work_order where order_id=? and visit_id=?", order, assignment)==1, "E1 assignmentId equals visitId");
                check(count("select count(*) from m2_time_window_slot where visit_id=? and status='LOCKED'", assignment)==2, "E1 dual locks");
                check(order.equals(post("/api/m2/reservations", elder, e1).path("orderId").asText()), "E1 repeat returns same order");
                String path="/api/m3/orders/"+order;
                call("POST", path+"/code", other, null, false, 403, 13002);
                call("POST", path+"/check-out", w1, Map.of("summary","test"), false, 409, 13007);
                String code=post(path+"/code", elder, null).path("code").asText();
                call("POST", path+"/check-in", w2, Map.of("code",code), false, 403, 13002);
                post(path+"/check-in", w1, Map.of("code",code));
                CLOCK.set(DATE, 11);
                post(path+"/check-out", w1, Map.of("summary","acceptance"));
                post(path+"/confirm", elder, null);
                var record=post(path+"/rating", elder, Map.of("rating",5,"comment","acceptance"));
                check(record.path("actualMinutes").asInt()==120, "E1 actual minutes 120");
                context.getBean(OnceBillingScheduler.class).scan();
                context.getBean(OnceBillingScheduler.class).scan();
                check(count("select count(*) from m2_once_settlement where order_id=? and amount=86.67", order)==1, "E1 one settlement 86.67 after repeat scan");
                check(count("select count(*) from m3_work_order where source_id=?",reservation)==1, "E1 one order after repeat request");

                System.out.println("SCENARIO E1 PASS");
                if (mode.equals("E7") || mode.equals("all")) {
                    call("PATCH","/api/m1/users/U-ELDER-02/status",admin,Map.of("status","PAUSED"),true);
                    int before=count("select count(*) from m2_reservation");
                    call("POST","/api/m2/reservations",other,request(DATE.plusDays(2),"MERGE-E7",false),false,403,10005);
                    check(count("select count(*) from m2_reservation")==before,"E7 suspended account creates no reservation");
                    check(count("select count(*) from m3_fulfillment_record where order_id=? and actual_minutes=120",order)==1,"E7 unauthorized requests did not alter E1 record");
                    int bills=count("select count(*) from m2_once_settlement");
                    String bill = db.queryForObject("select settlement_id from m2_once_settlement where order_id=?", String.class, order);
                    call("POST", "/api/m2/settlements/" + bill + "/review", elder,
                            Map.of("amount", 1, "reason", "acceptance"), false, 403, 10003);
                    check(count("select count(*) from m2_once_settlement")==bills
                            && count("select count(*) from m2_once_settlement where order_id=? and amount=86.67", order)==1, "E7 ordinary user cannot review");
                    System.out.println("SCENARIO E7 PARTIAL");
                }
            }
            if (mode.equals("E4") || mode.equals("all")) {
                LocalDate second=DATE.plusDays(1);
                CLOCK.set(second,9);
                availability(w1,"MERGE-AV2",second);
                availability(w2,"MERGE-AV3",second);
                var e4=post("/api/m2/reservations", elder, request(second,"MERGE-E4",false));
                String oldOrder=e4.path("orderId").asText();
                String oldAssignment=db.queryForObject("select assignment_id from m2_assignment where order_id=?",String.class,oldOrder);
                String oldWorker=e4.path("workerId").asText().equals("U-WORKER-01")?w1:w2;
                String oldPath="/api/m3/orders/"+oldOrder;
                String oldCode=post(oldPath+"/code",elder,null).path("code").asText();
                var replacement=post("/api/m2/assignments/"+oldAssignment+"/return",oldWorker,Map.of("reason","acceptance"));
                check(!oldAssignment.equals(replacement.path("assignmentId").asText()) && !replacement.path("assignmentId").asText().isBlank(),"E4 new assignment");
                check(count("select count(*) from m2_time_window_slot where visit_id=? and status='RELEASED'",oldAssignment)==2,"E4 two locks released");
                check(count("select count(*) from m2_assignment where assignment_id=? and status='RETURNED'",oldAssignment)==1,"E4 old assignment returned");
                String newAssignment = replacement.path("assignmentId").asText();
                check(count("select count(*) from m2_time_window_slot where visit_id=? and status='LOCKED'",newAssignment)==2,"E4 replacement has two locks");
                check(!e4.path("workerId").asText().equals(replacement.path("workerId").asText()),"E4 replacement worker differs");
                call("POST",oldPath+"/check-in",oldWorker,Map.of("code",oldCode),false,409,13007);
                check(count("select count(*) from m3_work_order where order_id=? and status='CANCELLED'",oldOrder)==1,"E4 old order cancelled");
                check(count("select count(*) from m3_work_order where source_id=? and status<>'CANCELLED'",e4.path("reservationId").asText())==1,"E4 exactly one valid order");
                System.out.println("SCENARIO E4 PASS");
            }
        }
    }
}
