package com.homecare.demo;

import com.homecare.core.auth.*;
import com.homecare.core.contract.*;
import com.homecare.core.contract.SettlementRecordDto.*;
import com.homecare.core.contract.visit.*;
import com.homecare.core.contract.visit.VisitTypes.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;

/** 单测试例一个实例。用 seedSource 注入已核验的上游发生项，不模拟 Spring 事务。 */
public final class MemoryKit implements M1PlatformFacade, TimeResourceFacade, ReservationFacade,
        ContractFacade, WorkOrderFacade, FulfillmentFacade, VisitContactFacade {
    public static final String E="U-ELDER-01", W="U-WORKER-01";
    private final Map<Key,Visit> sources=new HashMap<>(), locks=new HashMap<>();
    private final Set<Key> released=new HashSet<>();
    private final Map<Key,Order> orders=new LinkedHashMap<>();
    private final Map<Key,Evidence> results=new HashMap<>();
    private final Map<String,ContractSummary> contracts=new HashMap<>();
    private final Map<String,UserSummaryDto> users=new LinkedHashMap<>();
    private final Map<String,ServiceItemDto> catalog=new LinkedHashMap<>();
    private final Map<String,List<String>> skills=new HashMap<>();
    private String current=E;
    public LocalDate today=LocalDate.parse("2027-01-04");

    public MemoryKit() {
        user(E,RoleCode.ELDER,"张建国"); user("U-ELDER-02",RoleCode.ELDER,"陈淑芬");
        user(W,RoleCode.WORKER,"李桂兰"); user("U-WORKER-02",RoleCode.WORKER,"赵强");
        user("U-WORKER-03",RoleCode.WORKER,"孙梅"); user("U-ADMIN-01",RoleCode.ADMIN,"演示管理员");
        skills.put(W,List.of("SVC-01","SVC-02","SVC-03"));
        skills.put("U-WORKER-02",List.of("SVC-01","SVC-04","SVC-05"));
        skills.put("U-WORKER-03",List.of("SVC-02","SVC-03","SVC-04"));
        service("SVC-01","保洁整理","居家日常保洁",120,45);
        service("SVC-02","衣物洗护","衣物清洗与晾晒收纳",60,40);
        service("SVC-03","居家做饭","营养家常餐制作",90,50);
        service("SVC-04","日常协助","生鲜代购与整理入库",60,35);
        service("SVC-05","保洁整理","厨房油烟机与灶台深度清理",120,60);
    }
    private void user(String id, RoleCode role, String name) {
        users.put(id,new UserSummaryDto(id,role,name,UserStatus.ACTIVE));
    }
    private void service(String id,String category,String title,int minutes,int rate) {
        catalog.put(id,new ServiceItemDto(id,category,title,minutes,BigDecimal.valueOf(rate),true,title));
    }
    private static void check(boolean pass,int code) {
        if(!pass) throw new IllegalStateException(String.valueOf(code));
    }
    public void as(String user) { check(users.containsKey(user),10002); current=user; }
    public UserSummaryDto principal() { return users.get(current); }
    public Optional<UserSummaryDto> findUserById(String id) { return Optional.ofNullable(users.get(id)); }
    public UserSummaryDto requireUserWithRole(String id,RoleCode role) {
        check(users.containsKey(id),11002);
        check(users.get(id).role()==role,11006);
        return users.get(id);
    }
    public Optional<ServiceItemDto> findServiceById(String id) { return Optional.ofNullable(catalog.get(id)); }
    public List<ServiceItemDto> listActiveServices(String category) {
        return catalog.values().stream().filter(s->s.isActive() && (category==null || category.equals(s.category()))).toList();
    }
    public List<String> listWorkerSkillIds(String id) { return skills.getOrDefault(id,List.of()); }
    public List<UserSummaryDto> listActiveWorkersByServiceId(String id) {
        return users.values().stream().filter(u->u.status()==UserStatus.ACTIVE && listWorkerSkillIds(u.userId()).contains(id)).toList();
    }
    public void seedContract(ContractSummary c) { contracts.put(c.contractId(),c); }
    public void seedSource(Visit v) { sources.put(v.key(),v); }
    public Optional<Visit> assignment(String id) { return Optional.ofNullable(sources.get(new Key(Source.RESERVATION,id))); }
    public Optional<Visit> occurrence(String id) { return Optional.ofNullable(sources.get(new Key(Source.CONTRACT,id))); }
    public Optional<ContractSummary> contract(String id) { return Optional.ofNullable(contracts.get(id)); }

    public List<Conflict> check(List<Visit> visits) {
        var temp=new HashMap<>(locks);
        var errors=new ArrayList<Conflict>();
        for(var v:visits) {
            var old=temp.get(v.key());
            if(released.contains(v.key()) || old!=null && !old.equals(v)) {
                errors.add(new Conflict(v.key(),v.window().serviceDate(),"发生项失效或内容变化")); continue;
            }
            if(old!=null) continue;
            if(temp.values().stream().anyMatch(x->x.window().overlaps(v.window()) &&
                    (x.workerId().equals(v.workerId()) || x.elderId().equals(v.elderId()))))
                errors.add(new Conflict(v.key(),v.window().serviceDate(),"时间冲突"));
            temp.put(v.key(),v);
        }
        return errors;
    }
    public void lockAll(List<Visit> visits) {
        check(check(visits).isEmpty(),12003);
        visits.forEach(v->locks.put(v.key(),v));
    }
    public void release(Key k) { if(locks.remove(k)!=null) released.add(k); }
    public boolean holds(Visit v) { return v.equals(locks.get(v.key())); }
    public Optional<Order> find(Key k) { return Optional.ofNullable(orders.get(k)); }
    public Optional<Order> byOrderId(String id) {
        return orders.values().stream().filter(o->o.orderId().equals(id)).findFirst();
    }
    public List<Order> createAll(List<Visit> visits) {
        var temp=new LinkedHashMap<>(orders);
        var out=new ArrayList<Order>();
        for(var v:visits) {
            var o=temp.get(v.key());
            if(o!=null) check(o.visit().equals(v),13009);
            else {
                check(v.equals(sources.get(v.key())) && holds(v),13005);
                requireUserWithRole(v.elderId(),RoleCode.ELDER);
                requireUserWithRole(v.workerId(),RoleCode.WORKER);
                check(v.items().stream().allMatch(i->listWorkerSkillIds(v.workerId()).contains(i.serviceId())),13005);
                if(v.key().sourceType()==Source.RESERVATION)
                    check(temp.values().stream().noneMatch(x->x.status()!=State.CANCELLED &&
                        x.visit().key().sourceType()==Source.RESERVATION && x.visit().sourceId().equals(v.sourceId())),13009);
                o=new Order("MO-"+(temp.size()+1),v,State.PENDING_VISIT);
                temp.put(v.key(),o);
            }
            out.add(o);
        }
        orders.putAll(temp);
        return out;
    }
    public void cancel(Key k,String reason) {
        var o=find(k).orElseThrow(()->new IllegalStateException("13001"));
        check(o.status()==State.PENDING_VISIT || o.status()==State.CANCELLED,13007);
        orders.put(k,new Order(o.orderId(),o.visit(),State.CANCELLED));
    }
    public void seedEvidence(Evidence e) {
        var k=e.order().visit().key();
        orders.put(k,e.order()); results.put(k,e);
    }
    public Optional<Evidence> evidence(Key k) { return Optional.ofNullable(results.get(k)); }
    public List<Evidence> contractEvidence(String id,LocalDate start,LocalDate end) {
        return results.values().stream().filter(e->{
            var v=e.order().visit(); var d=v.window().serviceDate();
            return v.key().sourceType()==Source.CONTRACT && id.equals(v.sourceId()) && !d.isBefore(start) && d.isBefore(end);
        }).toList();
    }
    public History history(String elder,String worker) {
        var rows=results.values().stream().filter(e->e.order().status()==State.COMPLETED &&
                worker.equals(e.order().visit().workerId())).toList();
        var scores=rows.stream().map(Evidence::rating).filter(Objects::nonNull).mapToInt(i->i).summaryStatistics();
        return new History(scores.getAverage(),(int)scores.getCount(),
                (int)rows.stream().filter(e->elder.equals(e.order().visit().elderId())).count());
    }
    public Contact requireForCurrentWorker(String id) {
        var o=byOrderId(id).orElseThrow(()->new IllegalStateException("13001"));
        check(o.visit().workerId().equals(current) && today.equals(o.visit().window().serviceDate()) &&
                (o.status()==State.PENDING_VISIT || o.status()==State.IN_SERVICE),10003);
        return new Contact("000-DEMO","样例地址");
    }
    public static SettlementQueryProvider bills(SettlementType type, SettlementRecordDto... rows) {
        return new SettlementQueryProvider() {
            public SettlementType type() { return type; }
            public List<SettlementRecordDto> visibleTo(UserSummaryDto u) {
                return Stream.of(rows).filter(r->r.settlementType()==type && switch(u.role()) {
                    case ADMIN -> true;
                    case WORKER -> u.userId().equals(r.workerId());
                    case ELDER -> u.userId().equals(r.elderId());
                }).toList();
            }
        };
    }
}
