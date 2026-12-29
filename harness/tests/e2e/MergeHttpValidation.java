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

/** Runs real HTTP against an isolated, seeded PG16 database. Only the injected business clock is replaced. */
public final class MergeHttpValidation {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDate DATE = LocalDate.of(2027, 2, 8);
    private static final MutableClock CLOCK = new MutableClock();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static String base;
    private static JdbcTemplate db;
    private static boolean leaveRescheduled;

    @Configuration(proxyBeanMethods = false)
    static class TestClockConfig {
        @Bean @Primary Clock acceptanceClock() { return CLOCK; }
    }

    static class MutableClock extends Clock {
        private volatile Instant now;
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
        var json=raw(method,path,token,payload);
        int status=json.get("_http").asInt(), code=json.path("code").asInt(-1);
        if (ok ? !(status >= 200 && status < 300 && code == 0)
                : !(status >= 400 && status < 500 && code > 0))
            throw new AssertionError("Unexpected HTTP result for " + path + ": " + json.path("message").asText());
        if (expectedStatus != 0 && (status != expectedStatus || code != expectedCode))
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
            for (String id : java.util.List.of("m1_platform", "m2_dispatch", "m3_fulfillment", "m4_contract")) {
                boolean mounted = false;
                for (JsonNode module : modules) {
                    if (id.equals(module.path("id").asText()) && "LIVE".equals(module.path("mode").asText())) mounted = true;
                }
                check(mounted, "LIVE module " + id);
            }

            String mode = args.length == 0 ? "all" : args[0];
            check(context.getBean(ContractFacade.class).getClass().getName().contains("service.agreement"),"real M4 facade");
            if (java.util.Set.of("E2","E3","E5","E6").contains(mode)) {
                contracts(mode,elder,other,w1,w2,admin);
                System.out.println("SCENARIO "+mode+(leaveRescheduled?" PARTIAL":" PASS"));
                return;
            }
            if (!mode.equals("E4")) {
                availability(w1, "MERGE-AV1", DATE);
                var e1 = request(DATE, "MERGE-E1", true);
                check(post("/api/m2/reservations/preview",elder,e1).path("amount").asDouble()==86.67
                    && count("select count(*) from m2_time_window_slot")==0,"E1 preview without lock");
                var response = post("/api/m2/reservations", elder, e1);
                String order = response.path("orderId").asText();
                String reservation = response.path("reservationId").asText();
                check("MATCHED".equals(response.path("status").asText()), "E1 matched");
                String assignment = db.queryForObject("select assignment_id from m2_assignment where order_id=?", String.class, order);
                check(count("select count(*) from m2_assignment where assignment_id=? and score > 0", assignment)==1, "E1 persisted RFL score > 0");
                call("DELETE", "/api/m2/availability/MERGE-AV1", w1, null, false, 409, 12003);
                check(count("select count(*) from m2_availability where availability_id='MERGE-AV1'")==1, "E1 occupied availability cannot be withdrawn");
                check(count("select count(*) from m3_work_order where order_id=? and visit_id=?", order, assignment)==1, "E1 assignmentId equals visitId");
                check(count("select count(*) from m2_time_window_slot where visit_id=? and status='LOCKED'", assignment)==2, "E1 dual locks");
                check(order.equals(post("/api/m2/reservations", elder, e1).path("orderId").asText()), "E1 repeat returns same order");
                String path="/api/m3/orders/"+order;
                // 受限上门资料：仅当次有效指派劳务当天未签退前可读，禁止非指派人/老人读取
                var contactResp = HTTP.send(HttpRequest.newBuilder(URI.create(base + "/api/m1/orders/" + order + "/contact"))
                        .header("Authorization", "Bearer " + w1).GET().build(), HttpResponse.BodyHandlers.ofString());
                var contactJson = JSON.readTree(contactResp.body());
                check(contactResp.statusCode()==200 && contactJson.path("code").asInt()==0
                        && !contactJson.at("/data/phone").asText().isBlank()
                        && !contactJson.at("/data/address").asText().isBlank()
                        && contactResp.headers().firstValue("Cache-Control").orElse("").contains("no-store"),
                        "E1 assigned worker reads restricted contact with Cache-Control: no-store");
                call("GET", "/api/m1/orders/" + order + "/contact", w2, null, false, 403, 10003);
                call("GET", "/api/m1/orders/" + order + "/contact", elder, null, false, 403, 10003);
                call("POST", path+"/code", other, null, false, 403, 13002);
                call("POST", path+"/check-out", w1, Map.of("summary","test"), false, 409, 13007);
                if(mode.equals("E1") && "1".equals(System.getenv("HC_BROWSER"))){
                    browser("visit");
                    check(count("select count(*) from m3_rating where order_id=? and rating=5",order)==1 &&
                          count("select count(*) from m3_fulfillment_record where order_id=? and actual_minutes=120",order)==1,"UI rating and minutes");
                } else {
                    String code=post(path+"/code", elder, null).path("code").asText();
                    call("POST", path+"/check-in", w2, Map.of("code",code), false, 403, 13002);
                    post(path+"/check-in", w1, Map.of("code",code));
                    CLOCK.set(DATE, 11);
                    post(path+"/check-out", w1, Map.of("summary","acceptance"));
                    call("GET", "/api/m1/orders/" + order + "/contact", w1, null, false, 403, 10003);
                    post(path+"/confirm", elder, null);
                    var record=post(path+"/rating", elder, Map.of("rating",5,"comment","acceptance"));
                    check(record.path("actualMinutes").asInt()==120, "E1 actual minutes 120");
                }
                context.getBean(OnceBillingScheduler.class).scan();
                context.getBean(OnceBillingScheduler.class).scan();
                check(count("select count(*) from m2_once_settlement where order_id=? and amount=86.67", order)==1, "E1 one settlement 86.67 after repeat scan");
                check(count("select count(*) from m2_assignment where assignment_id=? and status='FINISHED'", assignment)==1, "E1 assignment marked FINISHED");
                check(count("select count(*) from m2_reservation where reservation_id=? and status='FINISHED'", reservation)==1, "E1 reservation marked FINISHED");
                check(count("select count(*) from m3_work_order where source_id=?",reservation)==1, "E1 one order after repeat request");

                check(count("select count(*) from m4_period_settlement")==0 && count("select count(*) from m3_work_order where status='COMPLETED'")==1,"E1 completed without contract payroll");
                var e1Bills = call("GET", "/api/m1/settlements", elder, null, true);
                check(e1Bills.path("total").asInt()==1 && "ONCE_ORDER".equals(e1Bills.at("/items/0/settlementType").asText()),
                        "E1 unified M1 settlements returns ONCE_ORDER bill");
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
                    contracts("E7",elder,other,w1,w2,admin);
                    System.out.println("SCENARIO E7 PASS");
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
                var returned=post("/api/m2/assignments/"+oldAssignment+"/return",oldWorker,Map.of("reason","acceptance"));
                check(oldAssignment.equals(returned.path("assignmentId").asText())
                        && "RETURNED".equals(returned.path("status").asText())
                        && e4.path("workerId").asText().equals(returned.path("workerId").asText())
                        && "acceptance".equals(returned.path("endReason").asText()),
                        "E4 return response returns original RETURNED assignment without leaking new worker");
                check(count("select count(*) from m2_time_window_slot where visit_id=? and status='RELEASED'",oldAssignment)==2,"E4 two locks released");
                check(count("select count(*) from m2_assignment where assignment_id=? and status='RETURNED' and end_reason='acceptance'",oldAssignment)==1,"E4 old assignment returned with reason");
                String reservationId = e4.path("reservationId").asText();
                String newAssignment = db.queryForObject("select assignment_id from m2_assignment where reservation_id=? and status='ACTIVE'",String.class,reservationId);
                String newWorkerId = db.queryForObject("select worker_id from m2_assignment where assignment_id=?",String.class,newAssignment);
                String newOrderId = db.queryForObject("select order_id from m2_assignment where assignment_id=?",String.class,newAssignment);
                check(!oldAssignment.equals(newAssignment) && !newAssignment.isBlank(),"E4 new assignment");
                check(count("select count(*) from m2_time_window_slot where visit_id=? and status='LOCKED'",newAssignment)==2,"E4 replacement has two locks");
                check(!e4.path("workerId").asText().equals(newWorkerId),"E4 replacement worker differs");
                call("POST",oldPath+"/check-in",oldWorker,Map.of("code",oldCode),false,409,13007);
                check(count("select count(*) from m3_work_order where order_id=? and status='CANCELLED'",oldOrder)==1,"E4 old order cancelled");
                check(count("select count(*) from m3_work_order where source_id=? and status<>'CANCELLED'",reservationId)==1,"E4 exactly one valid order");
                var newWorker=oldWorker.equals(w1)?w2:w1;
                var newPath="/api/m3/orders/"+newOrderId;
                post(newPath+"/check-in",newWorker,Map.of("code",post(newPath+"/code",elder,null).get("code").asText()));
                var late=raw("POST","/api/m2/assignments/"+newAssignment+"/return",newWorker,Map.of("reason","late"));
                check(count("select count(*) from m3_work_order where visit_id=? and status='IN_SERVICE'",newAssignment)==1,"in service cannot return");
                var solo=second.plusDays(2);
                availability(w1,"AV-SOLO",solo);
                var one=post(R,elder,request(solo,"SOLO",false));
                String soloAssignment = assignmentOf(one);
                var back=post("/api/m2/assignments/"+soloAssignment+"/return",w1,Map.of("reason","solo"));
                var waiting=count("select count(*) from m2_reservation where reservation_id=? and status='NO_CANDIDATE'",one.get("reservationId").asText());
                System.out.println("solo return: HTTP data.status="+back.path("status")+" assignment="+back.path("assignmentId")+" NO_CANDIDATE rows="+waiting);
                check(waiting==1 && count("select count(*) from m2_time_window_slot where service_date=? and status='LOCKED'",solo)==0,"no replacement leaves no locks");
                competeReturn(elder,w1,w2,second.plusDays(1));
                System.out.println("late return: "+late.get("_http")+"/"+late.get("code"));
                check(late.get("_http").asInt()==409 && late.get("code").asInt()==12007,"late return must be 409/12007");
                check("RETURNED".equals(back.path("status").asText()) && soloAssignment.equals(back.path("assignmentId").asText()),
                        "solo return reports original RETURNED assignment");
                System.out.println("SCENARIO E4 PASS");
            }
        }
    }

    static final String M="/api/m4/", C=M+"contracts", R="/api/m2/reservations";
    static final LocalDate JAN=LocalDate.of(2027,1,1);
    static Map<String,Object> terms(int h) {
        return Map.of("frequency","WEEKLY","weekdays",java.util.List.of(1),
            "startTime","%02d:00".formatted(h),"endTime","%02d:00".formatted(h+2),
            "items",java.util.List.of(Map.of("serviceId","SVC-01","minutes",80),
                                      Map.of("serviceId","SVC-02","minutes",40)),"monthlySalary",2800);
    }
    static JsonNode propose(String elder,String id,LocalDate start,LocalDate end,int h) throws Exception {
        return post(C,elder,Map.of("counterpartyId","U-WORKER-01","requestId",id,
            "startDate",start.toString(),"endDate",end.toString(),"terms",terms(h)));
    }
    static String decision(JsonNode j) {
        return M+"changes/"+j.path(j.has("changeId")?"changeId":"pendingChangeId").asText()+"/decision";
    }
    static final Map<String,Boolean> YES=Map.of("approved",true);
    static void tally(String id,int occurrences,int locks,int orders) {
        int o=count("select count(*) from m4_occurrence where contract_id=? and status<>'CANCELLED'",id);
        int l=count("select count(*) from m2_time_window_slot where source_type='CONTRACT' and source_id=? and status='LOCKED'",id);
        int w=count("select count(*) from m3_work_order where source_type='CONTRACT' and source_id=? and status<>'CANCELLED'",id);
        System.out.printf("contract=%s active occurrences=%d locks=%d orders=%d%n",id,o,l,w);
        check(o==occurrences && l==locks && w==orders,"contract counts");
    }
    static String visit(String id,int day,String elder,String w,boolean dispute) throws Exception {
        var date=JAN.withDayOfMonth(day);
        CLOCK.set(date,9);
        var order=db.queryForObject("select order_id from m4_occurrence where contract_id=? and service_date=?",String.class,id,date);
        var path="/api/m3/orders/"+order;
        post(path+"/check-in",w,Map.of("code",post(path+"/code",elder,null).get("code").asText()));
        CLOCK.set(date,11);
        post(path+"/check-out",w,Map.of("summary","acceptance"));
        if(dispute) post(path+"/exceptions",elder,Map.of("kind","DISPUTE","reason","服务质量争议"));
        else post(path+"/confirm",elder,null);
        return order;
    }
    static void contracts(String mode,String e,String other,String w,String outsider,String admin) throws Exception {
        CLOCK.set(JAN.minusDays(4),9);
        for(int d:new int[]{4,11,18,25}) availability(w,"AV-JAN-"+d,JAN.withDayOfMonth(d));
        if(mode.equals("E3")) { conflicts(e,other,w); return; }
        var j=propose(e,mode,JAN,JAN.plusDays(30),9);
        var id=j.get("contractId").asText();
        tally(id,0,0,0);
        if(mode.equals("E7")){
            check(call("GET",C+"/"+id,outsider,null,false,403,10003).isNull(),"no contract data disclosed");
            call("POST",decision(j),admin,YES,false);
            call("POST",decision(j),outsider,YES,false);
            call("GET",C+"/"+id,admin,null,true);
            call("POST",C,admin,Map.of("counterpartyId","U-WORKER-01","requestId","ADMIN","startDate","2027-01-01","endDate","2027-01-31","terms",terms(9)),false,403,10003);
            check(count("select count(*) from m4_service_contract")==1,"administrator cannot propose as party");
            check(count("select count(*) from m4_confirmation where actor_id<>'SYSTEM'")==1,"no proxy consent");
            tally(id,0,0,0);
        }
        for(int i=0;i<2;i++){
            check(post(decision(j),w,YES).path("status").asText().equals("ACTIVE"),"signed");
            tally(id,4,8,4);
            check(count("select count(*) from m4_confirmation where actor_id<>'SYSTEM'")==2,"exactly two votes");
        }
        boolean dispute=mode.equals("E6");
        var first=visit(id,4,e,w,dispute);
        if(mode.equals("E5")) { amendments(id,first,e,other,w,admin); return; }
        for(int day:new int[]{11,18,25}) visit(id,day,e,w,false);
        CLOCK.set(JAN.plusMonths(1),8);
        var close=C+"/"+id+"/close-month";
        var month=Map.of("periodStart",JAN.toString());
        var bill=post(close,admin,month).get("bill");
        var bid=bill.get("settlementId").asText();
        var review=M+"settlements/"+bid+"/review";
        var adjust=Map.of("amount",2600,"reason","争议裁定后核改");
        check(bill.get("amount").asDouble()==2800 && bill.get("status").asText().equals(dispute?"PENDING":"RECORDED"),"base 2800 "+bill.get("status"));
        check(count("select count(*) from m2_once_settlement")== (mode.equals("E7")?1:0),"no cross billing");
        if(dispute) {
            call("POST",review,admin,adjust,false,409,14005);
            check(count("select count(*) from m4_adjustment")==0,"unresolved dispute blocks final review");
            if("1".equals(System.getenv("HC_BROWSER"))){
                browser("dispute");
            } else {
                var caseId=call("GET","/api/m3/exceptions?orderId="+first,admin,null,true).at("/items/0/caseId").asText();
                post("/api/m3/exceptions/"+caseId+"/resolve",admin,Map.of("decision","TO_CONFIRM","note","核实签到签退"));
                post("/api/m3/orders/"+first+"/confirm",e,null);
                post(review,admin,adjust);
            }
            call("POST",review,admin,adjust,false,409,14005);
            check(count("select count(*) from m4_adjustment where settlement_id=? and old_amount=2800 and new_amount=2600 and reviewer_id='U-ADMIN-01' and reason=? and created_at is not null",bid,adjust.get("reason"))==1,"one audited adjustment");
            check(count("select count(*) from m4_period_settlement where status='ADJUSTED' and amount=2600")==1,"adjusted 2600");
        } else {
            check(post(close,admin,month).at("/bill/settlementId").asText().equals(bid),"idempotent close");
            if(mode.equals("E7")) {
                call("POST",review,e,adjust,false,403,10003);
                call("POST",review,w,adjust,false,403,10003);
                check(call("GET",M+"settlements?contractId="+id,outsider,null,true).path("items").isEmpty(),"outsider sees no salary");
                // M1 两轨账单统一只读聚合与跨账号隔离校验
                check(call("GET","/api/m1/settlements",e,null,true).path("total").asInt()==2,"E7 elder sees both ONCE_ORDER and CONTRACT_PERIOD bills");
                check(call("GET","/api/m1/settlements",w,null,true).path("total").asInt()==2,"E7 worker sees both ONCE_ORDER and CONTRACT_PERIOD bills");
                check(call("GET","/api/m1/settlements",admin,null,true).path("total").asInt()==2,"E7 admin sees both tracks globally");
                check(call("GET","/api/m1/settlements",outsider,null,true).path("total").asInt()==0,"E7 outsider sees zero unified bills");
                check(count("select count(*) from m4_adjustment")==0,"no unauthorized adjustments");
            }
            check(count("select count(*) from m4_period_settlement where amount=2800 and status='RECORDED'")==1,"recorded 2800");
        }
        check(count("select count(*) from m4_period_settlement")==1,"unique monthly bill");
        check(count("select count(*) from m3_fulfillment_record f join m3_work_order o using(order_id) where o.source_id=? and o.status='COMPLETED' and f.actual_minutes=120 and f.confirmed_at is not null",id)==4,"four real fulfillment records");
    }
    static void amendments(String id,String first,String e,String other,String w,String admin) throws Exception {
        var url=C+"/"+id+"/changes";
        for(String kind:new String[]{"PAUSE","RESUME"}){
            var day=JAN.withDayOfMonth(kind.equals("PAUSE")?5:6);
            CLOCK.set(day,8);
            var change=post(url,e,Map.of("kind",kind,"effectiveDate",day.toString(),"reason","验收"));
            var result=post(decision(change),w,YES);
            check(result.path("status").asText().equals(kind.equals("PAUSE")?"PAUSED":"ACTIVE"),kind);
        }
        var block=propose(other,"BLOCK",JAN.withDayOfMonth(18),JAN.withDayOfMonth(18),13);
        post(decision(block),w,YES);
        String active="select order_id from m3_work_order where source_id=? and status='PENDING_VISIT' order by order_id";
        var old=db.queryForList(active,String.class,id);
        check(old.size()==3,"three future orders after resume");
        for(int h:new int[]{13,15}){
            var change=post(url,e,Map.of("kind","AMEND","effectiveDate","2027-01-11","reason","调时","terms",terms(h)));
            if(h==13){
                call("POST",decision(change),w,YES,false,409,14003);
                check(old.equals(db.queryForList(active,String.class,id)) && count("select count(*) from m2_time_window_slot where source_id=? and status='LOCKED' and start_time='09:00'",id)==8,"amend rollback preserves original orders and locks");
                post(decision(change),w,Map.of("approved",false));
            } else {
                post(decision(change),w,YES);
                for(String key:old) check(count("select count(*) from m3_work_order o join m2_time_window_slot s using(visit_id) where o.order_id=? and o.status='CANCELLED' and s.status='RELEASED'",key)==2,"old order cancelled and both locks released");
                check(count("select count(*) from m3_work_order where source_id=? and status='PENDING_VISIT' and start_time='15:00'",id)==3,"future orders moved");
                check(count("select count(*) from m3_fulfillment_record where order_id=? and actual_minutes=120 and confirmed_at is not null",first)==1,"past record intact");
                tally(id,4,8,4);
            }
        }
        var leave=post(url,e,Map.of("kind","LEAVE","effectiveDate","2027-01-25","reason","请假"));
        post(decision(leave),w,YES);
        tally(id,3,6,3);
        // 15:00–17:00 → 14:00–16:00 重叠挪移预览（1 月 18 日 13:00–15:00 有第三方合同 BLOCK，应精确报 1 月 18 日冲突而非 1 月 11 日误报）
        var shiftPreviewChange=post(url,e,Map.of("kind","AMEND","effectiveDate","2027-01-11","reason","重叠挪时试算","terms",terms(14)));
        var shiftPreview=call("GET",M+"changes/"+shiftPreviewChange.get("changeId").asText()+"/preview",e,null,true);
        check(shiftPreview.path("conflicts").size()==1
                && "2027-01-18".equals(shiftPreview.at("/conflicts/0/serviceDate").asText()),
                "overlapping shift preview reports only third-party conflict on 2027-01-18");
        post(decision(shiftPreviewChange),w,Map.of("approved",false));
        var next=post(url,e,Map.of("kind","AMEND","effectiveDate","2027-01-11","reason","再次改时","terms",terms(11)));
        var nextPreview=call("GET",M+"changes/"+next.get("changeId").asText()+"/preview",e,null,true);
        check(nextPreview.path("windows").size()==2, "amend preview excludes accepted leave date");
        post(decision(next),w,YES);
        check(count("select count(*) from m4_change where contract_id=? and kind='LEAVE' and status='ACCEPTED'",id)==1,"accepted leave history retained");
        int restored=count("select count(*) from m3_work_order where source_id=? and service_date='2027-01-25' and status<>'CANCELLED'",id);
        check(restored==0, "accepted leave date not rescheduled by amend");
        tally(id,3,6,3);
        // 验证改约后月结 computeDifferences 不会因 CANCELLED 行吞掉 1 月 11/18 日的活发生项
        CLOCK.set(JAN.plusMonths(1),8);
        var closed=post(C+"/"+id+"/close-month",admin,Map.of("periodStart",JAN.toString()));
        var diffs=closed.path("differences").toString();
        check(diffs.contains("\"LEAVE\"") && diffs.contains("\"ABSENT\"") && diffs.contains("2027-01-11") && diffs.contains("2027-01-18"),
                "post-amend payroll inspects live occurrences without being shadowed by cancelled rows");
    }
    static void conflicts(String e,String other,String w) throws Exception {
        check(post(R,e,request(JAN.withDayOfMonth(25),"FIRST",true)).path("status").asText().equals("MATCHED"),"last Monday occupied");
        var j=propose(e,"CONFLICT",JAN,JAN.plusDays(30),9);
        var error=call("POST",decision(j),w,YES,false,409,14003);
        check(error.toString().contains("2027-01-25") && !error.toString().contains("U-"),"dated conflict without participant id");
        tally(j.get("contractId").asText(),0,0,0);
        check(count("select count(*) from m4_confirmation where actor_id<>'SYSTEM'")==1,"second vote rolled back");
        var reverse=propose(e,"REVERSE",JAN,JAN.withDayOfMonth(18),9);
        post(decision(reverse),w,YES);
        // 老人自身时段冲突 -> 409/12003；相邻 11:00 -> MATCHED
        for(String start:new String[]{"09:00","10:59","11:00"}){
            var input=new java.util.HashMap<>(request(JAN.withDayOfMonth(4),"REV-E-"+start.replace(":",""),false));
            input.put("startTime",start);
            input.put("endTime",LocalTime.parse(start).plusHours(1).toString());
            if (start.equals("11:00")) {
                check("MATCHED".equals(post(R,e,input).get("status").asText()),"reverse elder adjacent 11:00 MATCHED");
            } else {
                call("POST",R,e,input,false,409,12003);
            }
        }
        // 仅劳务被合同占用（另一老人 Elder2 发起）-> NO_CANDIDATE；相邻 11:00 -> MATCHED
        for(String start:new String[]{"09:00","10:59","11:00"}){
            var input=new java.util.HashMap<>(request(JAN.withDayOfMonth(11),"REV-W-"+start.replace(":",""),false));
            input.put("startTime",start);
            input.put("endTime",LocalTime.parse(start).plusHours(1).toString());
            var state=post(R,other,input).get("status").asText();
            check(state.equals(start.equals("11:00")?"MATCHED":"NO_CANDIDATE"),"reverse worker-only "+start+" "+state);
        }
        // 并发双轨抢窗 #1：同老人 + 同劳务（胜方一单两锁，败方合同 14003 或临时 12003，禁止 500）
        var date=JAN.plusMonths(1);
        availability(w,"AV-RACE",date);
        var race=propose(e,"RACE",date,date,9);
        var barrier=new java.util.concurrent.CyclicBarrier(2);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->{barrier.await();return raw("POST",R,e,request(date,"CONCURRENT",true));});
            var b=pool.submit(()->{barrier.await();return raw("POST",decision(race),w,YES);});
            var resp=b.get();
            var temporary=a.get();
            var state=temporary.at("/data/status").asText();
            var locked=count("select count(*) from m2_time_window_slot where service_date=? and status='LOCKED'",date);
            var created=count("select count(*) from m3_work_order where service_date=?",date);
            System.out.println("race(same-elder): temporary="+temporary.get("_http")+"/"+temporary.get("code")+"("+state+") contract="+resp.get("_http")+"/"+resp.get("code")+" locks="+locked+" orders="+created);
            check(locked==2 && created==1,"single race winner, two locks");
            check((state.equals("MATCHED") && resp.get("_http").asInt()==409 && resp.get("code").asInt()==14003) ||
                (temporary.get("_http").asInt()==409 && temporary.get("code").asInt()==12003 && resp.get("code").asInt()==0),
                "cross-track same-elder concurrent winner");
        }
        // 并发双轨抢窗 #2：不同老人竞争同一劳务（验证保存点回滚，败方合同 14003 或临时 NO_CANDIDATE，禁止 500）
        var date2=date.plusWeeks(1);
        availability(w,"AV-RACE-2",date2);
        var race2=propose(e,"RACE-2",date2,date2,9);
        var barrier2=new java.util.concurrent.CyclicBarrier(2);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->{barrier2.await();return raw("POST",R,other,request(date2,"CONCURRENT-W",true));});
            var b=pool.submit(()->{barrier2.await();return raw("POST",decision(race2),w,YES);});
            var resp=b.get();
            var temporary=a.get();
            var state=temporary.at("/data/status").asText();
            var locked=count("select count(*) from m2_time_window_slot where service_date=? and status='LOCKED'",date2);
            var created=count("select count(*) from m3_work_order where service_date=?",date2);
            System.out.println("race(same-worker): temporary="+temporary.get("_http")+"/"+temporary.get("code")+"("+state+") contract="+resp.get("_http")+"/"+resp.get("code")+" locks="+locked+" orders="+created);
            check(locked==2 && created==1,"single worker race winner, two locks");
            check((state.equals("MATCHED") && resp.get("_http").asInt()==409 && resp.get("code").asInt()==14003) ||
                (state.equals("NO_CANDIDATE") && resp.get("code").asInt()==0),
                "cross-track same-worker concurrent winner");
        }
    }

    static JsonNode raw(String method,String path,String token,Object payload) throws Exception {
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
        if(json.path("traceId").asText().isEmpty()) throw new AssertionError("missing traceId");
        return ((com.fasterxml.jackson.databind.node.ObjectNode)json).put("_http",response.statusCode());
    }

    static String assignmentOf(JsonNode reservation) {
        return db.queryForObject("select assignment_id from m2_assignment where order_id=? and status='ACTIVE'",
                String.class,reservation.get("orderId").asText());
    }

    static void competeReturn(String e,String w1,String w2,LocalDate d) throws Exception {
        CLOCK.set(d,9);
        availability(w1,"AV-R1",d);
        availability(w2,"AV-R2",d);
        var job=post(R,e,request(d,"RETURN-RACE",false));
        var path="/api/m3/orders/"+job.get("orderId").asText();
        var code=post(path+"/code",e,null).get("code").asText();
        var w=job.get("workerId").asText().equals("U-WORKER-01")?w1:w2;
        var back="/api/m2/assignments/"+assignmentOf(job)+"/return";
        var barrier=new java.util.concurrent.CyclicBarrier(2);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->{barrier.await();return raw("POST",path+"/check-in",w,Map.of("code",code));});
            var b=pool.submit(()->{barrier.await();return raw("POST",back,w,Map.of("reason","race"));});
            var x=a.get(); var y=b.get();
            var active=count("select count(*) from m3_work_order where service_date=? and status<>'CANCELLED'",d);
            var locks=count("select count(*) from m2_time_window_slot where service_date=? and status='LOCKED'",d);
            System.out.println("return race: checkin="+x.get("code")+" return="+y.get("code")+" active="+active+" locks="+locks);
            check(active==1 && locks==2,"one active visit with two locks");
            check((x.get("code").asInt()==0 && y.get("_http").asInt()==409) ||
                (y.get("code").asInt()==0 && x.get("_http").asInt()==409),"serialized return and check-in");
        }
    }

    static void browser(String flow) throws Exception {
        var out=java.nio.file.Files.createDirectory(java.nio.file.Path.of(System.getenv("HC_PROOF"),flow));
        var child=new ProcessBuilder("python3","harness/tests/e2e/visit.py",base,out.toString()).inheritIO().start();
        try {
            for(int i=0;i<900 && child.isAlive();i++){
                if(java.nio.file.Files.exists(out.resolve("advance")) && !java.nio.file.Files.exists(out.resolve("advanced"))){
                    CLOCK.set(DATE,11);
                    java.nio.file.Files.createFile(out.resolve("advanced"));
                }
                Thread.sleep(100);
            }
            check(!child.isAlive() && child.exitValue()==0,"browser "+flow);
        } finally { if(child.isAlive()) child.destroy(); }
    }
}
