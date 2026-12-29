package com.homecare.service.dispatch;

import com.homecare.contract.visit.TimeResourceFacade;
import com.homecare.contract.visit.VisitTypes.*;
import com.homecare.domain.dispatch.*;
import com.homecare.domain.dispatch.SlotRecord.SlotKey;
import com.homecare.repository.dispatch.InMemoryTimeResourceStore;
import com.homecare.repository.dispatch.TimeResourceStore;
import java.time.LocalDate;
import java.util.*;

/**
 * M2-01 共享时间资源服务。实现 TimeResourceFacade，供 M2 派单、M4 合同复用。
 *
 * <p>规则（ADR-003）：一次上门为老人与劳务各锁一行；同一 ownerId 在时间区间上排他；
 * 区间左闭右开 [start,end)；相同 key 且内容完全一致重复锁返回成功；已释放的 key 不复活；
 * 批次 lockAll 要么全成功要么全部不写入（对应数据库的保存点 + 排他约束）。</p>
 *
 * <p>判定逻辑与存储解耦：默认 {@link InMemoryTimeResourceStore} 供 T01~T11 独立回归，
 * Spring 装配注入 PostgreSQL 版仓储（PG16 gist EXCLUDE 约束兜底），业务判定不变。</p>
 */
public class TimeResourceService implements TimeResourceFacade {

    private final TimeResourceStore store;

    /** 领域回归用：内存仓储。 */
    public TimeResourceService() { this(new InMemoryTimeResourceStore()); }

    public TimeResourceService(TimeResourceStore store) { this.store = store; }

    /** 发布可接单时段：与本人同日区间重叠则 12003。 */
    public Availability publish(String availabilityId, String workerId, LocalDate date,
                                java.time.LocalTime start, java.time.LocalTime end) {
        Availability a = new Availability(availabilityId, workerId, date, start, end);
        boolean conflict = store.availabilities().stream().anyMatch(x -> x.overlaps(a));
        if (conflict) throw new M2Exception(12003);
        store.saveAvailability(a);
        return a;
    }

    /**
     * 撤回可接单时段：若该时段被覆盖中的有效任务占用则 12003（对应 T11）。
     * 调用方传入判定函数：给定 availability 返回是否存在覆盖它的有效占用。
     */
    public Availability withdraw(String availabilityId, java.util.function.Predicate<Availability> occupied) {
        Availability a = store.availabilities().stream()
                .filter(x -> x.availabilityId().equals(availabilityId)).findFirst()
                .orElseThrow(() -> new M2Exception(12002));
        if (occupied.test(a)) throw new M2Exception(12003);
        store.removeAvailability(availabilityId);
        return a;
    }

    public List<Availability> listAvailability(String workerId, LocalDate date) {
        return store.availabilities().stream()
                .filter(a -> (workerId == null || a.workerId().equals(workerId))
                        && (date == null || a.serviceDate().equals(date)))
                .sorted(Comparator.comparing(Availability::serviceDate).thenComparing(Availability::startTime))
                .toList();
    }

    /** 合并某人某日的可用时段并判断能否完整覆盖窗口。 */
    public boolean canCover(String workerId, Window window) {
        List<Availability> merged = Availability.merge(listAvailability(workerId, window.serviceDate()));
        return Availability.covers(merged, window);
    }

    /** 个人/监管日历：返回某 owner 在给定日的 LOCKED 占用。 */
    public List<SlotRecord> slots(String ownerId, LocalDate date) {
        return store.lockedSlots().stream()
                .filter(s -> (ownerId == null || s.ownerId().equals(ownerId))
                        && (date == null || s.serviceDate().equals(date)))
                .sorted(Comparator.comparing(SlotRecord::serviceDate)
                        .thenComparing(SlotRecord::startTime).thenComparing(SlotRecord::ownerId))
                .toList();
    }

    /** 检查指定账号在给定窗口内是否已有 LOCKED 占用重叠（左闭右开）。 */
    public boolean hasOverlap(String ownerId, Window window) {
        return slots(ownerId, window.serviceDate()).stream().anyMatch(s ->
                s.startTime().isBefore(window.endTime()) && window.startTime().isBefore(s.endTime()));
    }

    private static List<SlotRecord> toSlots(Visit v) {
        String roleElder = "ELDER", roleWorker = "WORKER";
        return List.of(
                new SlotRecord(v.key().sourceType(), v.sourceId(), v.key().visitId(),
                        v.elderId(), roleElder, v.window().serviceDate(),
                        v.window().startTime(), v.window().endTime()),
                new SlotRecord(v.key().sourceType(), v.sourceId(), v.key().visitId(),
                        v.workerId(), roleWorker, v.window().serviceDate(),
                        v.window().startTime(), v.window().endTime()));
    }

    /** 检查一批 Visit 是否可锁，返回冲突；不写入。重复同 key 相同内容视为幂等通过。 */
    @Override
    public List<Conflict> check(List<Visit> visits) {
        Map<SlotKey, SlotRecord> temp = new HashMap<>();
        for (SlotRecord s : store.lockedSlots()) temp.put(s.key(), s);
        List<Conflict> errors = new ArrayList<>();
        for (Visit v : visits) {
            String idem = v.key().idempotencyKey();
            if (store.releasedKeys().contains(idem)) {
                errors.add(new Conflict(v.key(), v.window().serviceDate(), "发生项已释放不可复活"));
                continue;
            }
            List<SlotRecord> slots = toSlots(v);
            boolean sameAlready = slots.stream().allMatch(s -> {
                SlotRecord old = temp.get(s.key());
                return old != null && old.equals(s);
            });
            if (sameAlready) continue;
            boolean changedAlready = slots.stream().anyMatch(s -> {
                SlotRecord old = temp.get(s.key());
                return old != null && !old.equals(s);
            });
            if (changedAlready) {
                errors.add(new Conflict(v.key(), v.window().serviceDate(), "发生项内容变化"));
                continue;
            }
            boolean overlap = false;
            for (SlotRecord s : slots) {
                if (temp.values().stream().anyMatch(x -> x.overlaps(s))) { overlap = true; break; }
            }
            if (overlap) {
                errors.add(new Conflict(v.key(), v.window().serviceDate(), "时间冲突"));
                continue;
            }
            for (SlotRecord s : slots) temp.put(s.key(), s);
        }
        return errors;
    }

    /** 批次原子占用；任一冲突则整批不写入并抛 12003。按 (serviceDate, ownerId, startTime, visitId) 全局排序加锁。 */
    @Override
    public void lockAll(List<Visit> visits) {
        List<Conflict> conflicts = check(visits);
        if (!conflicts.isEmpty()) {
            List<LocalDate> dates = conflicts.stream().map(Conflict::date).filter(Objects::nonNull).distinct().toList();
            throw new M2ConflictException(dates, null);
        }
        List<SlotRecord> batch = new ArrayList<>();
        for (Visit v : visits) batch.addAll(toSlots(v));
        batch.sort(Comparator.comparing(SlotRecord::serviceDate)
                .thenComparing(SlotRecord::ownerId)
                .thenComparing(SlotRecord::startTime)
                .thenComparing(SlotRecord::visitId));
        store.saveSlots(batch);
    }

    /** 释放一个发生项的双人占用；释放后该 key 不再可复活。 */
    @Override
    public void release(Key key) {
        store.release(key.sourceType(), key.visitId(), key.idempotencyKey());
    }

    @Override
    public boolean holds(Visit visit) {
        Map<SlotKey, SlotRecord> current = new HashMap<>();
        for (SlotRecord s : store.lockedSlots()) current.put(s.key(), s);
        return toSlots(visit).stream().allMatch(s -> s.equals(current.get(s.key())));
    }
}
