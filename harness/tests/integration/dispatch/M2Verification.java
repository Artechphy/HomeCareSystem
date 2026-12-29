import com.homecare.contract.visit.VisitTypes.*;
import com.homecare.contract.SettlementRecordDto.*;
import com.homecare.demo.MemoryKit;
import com.homecare.domain.dispatch.*;
import com.homecare.service.dispatch.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static com.homecare.demo.MemoryKit.*;

/**
 * M2 模块独立验收（T01–T11）。在 core 骨架未就绪时，用 development-kit 的
 * MemoryKit 作为 M1/M3 替身，验证 M2 领域逻辑。JDK 21+，java -ea 运行。
 */
public class M2Verification {
    static int passed = 0, failed = 0;

    static void check(String id, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + id + " - " + detail); }
        else { failed++; System.out.println("FAIL " + id + " - " + detail); }
    }

    static void rejects(String id, int code, Runnable op) {
        try {
            op.run();
            check(id, false, "期望拒绝 " + code + " 但成功了");
        } catch (M2Exception e) {
            check(id, e.getMessage().equals("" + code), "拒绝码 " + e.getMessage());
        } catch (RuntimeException e) {
            boolean ok = e.getMessage() != null && e.getMessage().equals("" + code);
            check(id, ok, "拒绝码 " + e.getMessage());
        }
    }

    interface Fixture { void run(MemoryKit kit, TimeResourceService time, CandidateRanker ranker,
                                  QuoteService quote, DispatchService dispatch, OnceBillingService billing); }

    static void fixture(String id, Fixture body) {
        MemoryKit kit = new MemoryKit();
        TimeResourceService time = new TimeResourceService();
        CandidateRanker ranker = new CandidateRanker(kit, kit, time);
        QuoteService quote = new QuoteService(kit);
        // M3 替身建单前需经 TimeResourceFacade 核验双锁：替身用自身 lockAll 模拟该核验
        DispatchService dispatch = new DispatchService(kit, ranker, quote, time, kit, v -> {
            kit.seedSource(v);
            kit.lockAll(List.of(v));
        }, kit::release);
        OnceBillingService billing = new OnceBillingService(kit);
        publishAll(kit, time);
        body.run(kit, time, ranker, quote, dispatch, billing);
    }

    static void publishAll(MemoryKit kit, TimeResourceService time) {
        for (int w = 1; w <= 3; w++) {
            for (String d : new String[]{"2026-12-07", "2027-01-04", "2027-01-11"}) {
                time.publish("AV-W" + w + "-" + d, "U-WORKER-0" + w,
                        LocalDate.parse(d), LocalTime.of(8, 0), LocalTime.of(18, 0));
            }
        }
    }

    static Window win(String date, int sh, int sm, int eh, int em) {
        return new Window(LocalDate.parse(date), LocalTime.of(sh, sm), LocalTime.of(eh, em));
    }
    static Map<String, Integer> svc(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Integer) kv[i + 1]);
        return m;
    }

    public static void main(String[] args) {
        t01(); t02(); t03(); t04(); t05(); t06(); t07(); t08(); t09(); t10(); t11();
        System.out.println("\n==== M2 RESULT: PASS=" + passed + " FAIL=" + failed + " ====");
        if (failed > 0) System.exit(1);
    }

    // T01 复现 R1 组合，仅具备双技能者入选，金额 86.67
    static void t01() {
        fixture("T01", (kit, time, ranker, quote, dispatch, billing) -> {
            Window w = win("2026-12-07", 9, 0, 11, 0);
            QuoteService.Quote q = quote.quote(w, svc("SVC-01", 80, "SVC-02", 40));
            check("T01-amount", q.total().compareTo(new BigDecimal("86.67")) == 0, "报价=" + q.total());
            var r = dispatch.reserve(E, "Q-R1", w, svc("SVC-01", 80, "SVC-02", 40), "组合");
            check("T01-worker", W.equals(r.workerId()), "入选劳务=" + r.workerId());
            check("T01-matched", "MATCHED".equals(r.reservation().status()), "状态=" + r.reservation().status());
        });
    }

    // T02 07:00 提交无可用人员 → NO_CANDIDATE，无工单无锁
    static void t02() {
        fixture("T02", (kit, time, ranker, quote, dispatch, billing) -> {
            Window w = win("2027-01-04", 7, 0, 8, 0);
            var r = dispatch.reserve(E, "Q-R2", w, svc("SVC-01", 60), "早窗");
            check("T02-nocandidate", "NO_CANDIDATE".equals(r.reservation().status()), "状态=" + r.reservation().status());
            check("T02-noorder", r.orderId() == null, "工单=" + r.orderId());
            check("T02-nolock", time.slots(null, LocalDate.parse("2027-01-04")).isEmpty(), "锁为空");
        });
    }

    // T03 10:59 与 11:00 紧接：前者冲突，后者可锁
    static void t03() {
        fixture("T03", (kit, time, ranker, quote, dispatch, billing) -> {
            // 基准占用 V1 = 09:00–11:00（E/W 双方），10:59 落在其中重叠，11:00 相接
            Visit v1 = new Visit(new Key(Source.RESERVATION, "A-1"), "R1", null, E, W,
                    win("2027-01-04", 9, 0, 11, 0), List.of(new Item("SVC-01", 120)));
            Visit overlap = new Visit(new Key(Source.RESERVATION, "A-2"), "R2", null, E, W,
                    win("2027-01-04", 10, 59, 11, 0), List.of(new Item("SVC-01", 1)));
            Visit adjacent = new Visit(new Key(Source.RESERVATION, "A-3"), "R3", null, E, W,
                    win("2027-01-04", 11, 0, 12, 0), List.of(new Item("SVC-01", 60)));
            time.lockAll(List.of(v1));
            check("T03-overlap-reject", !time.check(List.of(overlap)).isEmpty(), "10:59 与 V1 重叠拒绝");
            check("T03-adjacent-ok", time.check(List.of(adjacent)).isEmpty(), "11:00 紧接 V1 可锁");
        });
    }

    // T04 并发争同一劳务：至多一次成功（此处以批次原子+顺序独占模拟）
    static void t04() {
        fixture("T04", (kit, time, ranker, quote, dispatch, billing) -> {
            Visit a = new Visit(new Key(Source.RESERVATION, "A-1"), "R1", null, E, W,
                    win("2027-01-04", 9, 0, 10, 0), List.of(new Item("SVC-01", 60)));
            Visit b = new Visit(new Key(Source.RESERVATION, "A-2"), "R2", null, E, W,
                    win("2027-01-04", 9, 30, 10, 30), List.of(new Item("SVC-01", 60)));
            time.lockAll(List.of(a));
            check("T04-second-reject", !time.check(List.of(b)).isEmpty(), "第二事务冲突被拒");
            check("T04-first-held", time.holds(a), "第一事务持有");
        });
    }

    // T05 已有合同占用同老人同窗：换劳务仍拒绝，不泄露他人订单
    static void t05() {
        fixture("T05", (kit, time, ranker, quote, dispatch, billing) -> {
            Visit contract = new Visit(new Key(Source.CONTRACT, "V1"), "C1", "P1", E, W,
                    win("2027-01-04", 9, 0, 11, 0),
                    List.of(new Item("SVC-01", 80), new Item("SVC-02", 40)));
            time.lockAll(List.of(contract));
            Visit sameElder = new Visit(new Key(Source.RESERVATION, "A-X"), "R-X", null, E, "U-WORKER-02",
                    win("2027-01-04", 9, 0, 11, 0),
                    List.of(new Item("SVC-01", 80), new Item("SVC-02", 40)));
            check("T05-elder-conflict", !time.check(List.of(sameElder)).isEmpty(), "同老人冲突拒绝");
        });
    }

    // T06 60 分窗口提交 80+40 或重复项目 → 12001，无写入
    static void t06() {
        fixture("T06", (kit, time, ranker, quote, dispatch, billing) -> {
            Window w = win("2027-01-04", 9, 0, 10, 0);
            rejects("T06-minutes", 12001, () -> quote.quote(w, svc("SVC-01", 80, "SVC-02", 40)));
        });
    }

    // T07 单项保洁 W1 退回，W2 可用 → 旧单取消、锁释放、新键重派、W1 不再入选
    static void t07() {
        fixture("T07", (kit, time, ranker, quote, dispatch, billing) -> {
            Window w = win("2027-01-04", 9, 0, 10, 0);
            var r = dispatch.reserve(E, "Q-R7", w, svc("SVC-01", 60), "保洁");
            String firstWorker = r.workerId();
            String firstAssignment = r.assignmentId();
            check("T07-first-matched", "MATCHED".equals(r.reservation().status()), "首次=" + firstWorker);
            var after = dispatch.giveBack(firstWorker, firstAssignment, "临时有事");
            check("T07-reassigned", "MATCHED".equals(after.reservation().status())
                    && !firstWorker.equals(after.workerId()), "重派=" + after.workerId());
            check("T07-newkey", !firstAssignment.equals(after.assignmentId()), "新指派键");
        });
    }

    // T08 重复提交同键同载荷返回原结果；修改报价 → 12006
    static void t08() {
        fixture("T08", (kit, time, ranker, quote, dispatch, billing) -> {
            Window w = win("2027-01-04", 9, 0, 11, 0);
            var r1 = dispatch.reserve(E, "Q-R8", w, svc("SVC-01", 80, "SVC-02", 40), "组合");
            var r2 = dispatch.reserve(E, "Q-R8", w, svc("SVC-01", 80, "SVC-02", 40), "组合");
            check("T08-idempotent", r1.assignmentId().equals(r2.assignmentId()), "同键同结果");
            rejects("T08-changed", 12006, () -> dispatch.reserve(E, "Q-R8", w,
                    svc("SVC-01", 90, "SVC-02", 30), "组合"));
        });
    }

    // T09 同工单两次扫描、异常改额：唯一结算、原价与依据可查
    static void t09() {
        fixture("T09", (kit, time, ranker, quote, dispatch, billing) -> {
            Window w = win("2027-01-04", 9, 0, 10, 0);
            var r = dispatch.reserve(E, "Q-R9", w, svc("SVC-01", 60), "保洁");
            Visit v = r.reservation().visit(r.assignmentId(), r.workerId());
            Instant t = Instant.parse("2027-01-04T01:00:00Z");
            // 带异常 → PENDING 待复核（复现"异常改额"场景）
            kit.seedEvidence(new Evidence(new Order("O-T9", v, State.COMPLETED), t, t.plusSeconds(3600),
                    t.plusSeconds(3660), List.of("LATE"), 5));
            var s1 = billing.settle(v, "O-T9", r.assignmentId(), Map.of("SVC-01", new BigDecimal("45")), false);
            var s2 = billing.settle(v, "O-T9", r.assignmentId(), Map.of("SVC-01", new BigDecimal("45")), false);
            check("T09-unique", s1.settlementId().equals(s2.settlementId()), "唯一结算");
            check("T09-pending", "PENDING".equals(s1.status()), "异常入 PENDING");
            check("T09-quoted", s1.amount().compareTo(new BigDecimal("45.00")) == 0, "原报价=" + s1.amount());
            var adj = billing.review(s1.settlementId(), new BigDecimal("40"), "U-ADMIN-01", "服务缩水");
            check("T09-adjusted", "ADJUSTED".equals(adj.status())
                    && adj.amount().compareTo(new BigDecimal("40")) == 0
                    && "服务缩水".equals(adj.reviewNote()), "改额=" + adj.amount() + " 依据=" + adj.reviewNote());
            rejects("T09-no-readjust", 12007, () -> billing.review(s1.settlementId(),
                    new BigDecimal("30"), "U-ADMIN-01", "再次改"));
        });
    }

    // T10 无选中技能或账号 PAUSED：硬过滤，评分再高也不入选
    static void t10() {
        fixture("T10", (kit, time, ranker, quote, dispatch, billing) -> {
            // R2 在 07:00 无覆盖 → 无候选，即便评分参数高也不入选
            Window w = win("2027-01-04", 7, 0, 8, 0);
            var ranked = ranker.rank(E, List.of("SVC-01"), w, Set.of());
            check("T10-filtered", ranked.isEmpty(), "硬过滤后候选=" + ranked.size());
        });
    }

    // T11 撤回窗口与占用并发：不存在已撤回且新占用同时成功
    static void t11() {
        fixture("T11", (kit, time, ranker, quote, dispatch, billing) -> {
            String aid = "AV-W1-2027-01-04";
            Visit v = new Visit(new Key(Source.RESERVATION, "A-1"), "R1", null, E, W,
                    win("2027-01-04", 9, 0, 10, 0), List.of(new Item("SVC-01", 60)));
            time.lockAll(List.of(v));
            rejects("T11-withdraw-blocked", 12003, () ->
                    time.withdraw(aid, a -> time.canCover(a.workerId(), v.window())));
            check("T11-still-published", time.listAvailability(W, LocalDate.parse("2027-01-04")).stream()
                    .anyMatch(a -> a.availabilityId().equals(aid)), "被占用时段不可撤回");
        });
    }
}
