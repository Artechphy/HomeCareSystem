import com.homecare.demo.MemoryKit;
import static com.homecare.demo.MemoryKit.*;
import com.homecare.core.contract.SettlementRecordDto;
import com.homecare.core.contract.SettlementRecordDto.*;
import com.homecare.core.contract.visit.VisitTypes.*;
import java.util.*;
import java.time.*;
import java.math.BigDecimal;

public class Smoke {
    static void rejects(int code,Runnable op) {
        try { op.run(); throw new AssertionError("expected "+code); }
        catch(IllegalStateException | IllegalArgumentException e) { assert e.getMessage().equals(""+code): e; }
    }
    static Visit make(String id,int day) {
        return new Visit(new Key(Source.CONTRACT,id),"C1","P1",E,W,
            new Window(LocalDate.of(2027,1,day),LocalTime.of(9,0),LocalTime.of(11,0)),
            List.of(new Item("SVC-01",80),new Item("SVC-02",40)));
    }
    public static void main(String[] args) {
        var kit=new MemoryKit();
        assert kit.listActiveWorkersByServiceId("SVC-01").size()==2;
        var a=make("V1",4); var b=make("V2",11); var c=make("V3",4);
        rejects(12001,()->new Visit(a.key(),"C1","P1",E,W,a.window(),List.of(new Item("SVC-01",80))));
        rejects(12003,()->kit.lockAll(List.of(a,b,c)));
        assert !kit.holds(b);
        kit.seedContract(new ContractSummary("C1",E,W,"ACTIVE",kit.today.withDayOfMonth(1),kit.today.withDayOfMonth(31)));
        assert kit.contract("C1").isPresent();
        kit.seedSource(a); kit.lockAll(List.of(a,b));
        rejects(13005,()->kit.createAll(List.of(a,b)));
        assert kit.find(a.key()).isEmpty();
        kit.seedSource(b);
        var orders=kit.createAll(List.of(a,b));
        var o=orders.getFirst();
        assert kit.create(a).equals(o);
        rejects(13009,()->kit.create(make("V1",5)));
        rejects(10003,()->kit.requireForCurrentWorker(o.orderId()));
        kit.as(W); assert kit.requireForCurrentWorker(o.orderId()).address()!=null;
        var now=Instant.parse("2027-01-04T01:00:00Z");
        kit.seedEvidence(new Evidence(new Order(o.orderId(),a,State.COMPLETED),now,now.plusSeconds(7200),now.plusSeconds(7260),List.of(),5));
        assert kit.history(E,W).averageStars()==5 && kit.contractEvidence("C1",kit.today,kit.today.plusDays(1)).size()==1;
        rejects(13007,()->kit.cancel(a.key(),"迟到"));
        kit.cancel(b.key(),"请假"); kit.release(b.key());
        var r=new Visit(new Key(Source.RESERVATION,"A1"),"R1",null,E,W,b.window(),b.items());
        kit.seedSource(r); kit.lockAll(List.of(r));
        assert kit.assignment("A1").get().equals(r) && kit.create(r).equals(kit.create(r));
        var t=OffsetDateTime.now();
        var once=new SettlementRecordDto("B1",SettlementType.ONCE_ORDER,"O1",E,W,"按次",new BigDecimal("86.67"),SettlementStatus.RECORDED,t);
        var period=new SettlementRecordDto("B2",SettlementType.CONTRACT_PERIOD,"C1",E,W,"月薪",new BigDecimal("2800"),SettlementStatus.PENDING,t);
        var providers=Arrays.stream(SettlementType.values()).map(type->bills(type,once,period)).toList();
        assert providers.stream().flatMap(p->p.visibleTo(kit.principal()).stream()).count()==2;
        kit.as("U-ELDER-02");
        assert providers.stream().allMatch(p->p.visibleTo(kit.principal()).isEmpty());
        System.out.println("PASS Java fixtures: retry, payload, source, lock batch, evidence, reassignment, privacy and bills");
    }
}
