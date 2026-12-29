package com.homecare.repository.dispatch;

import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.domain.dispatch.Availability;
import com.homecare.domain.dispatch.SlotRecord;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 时间资源仓储的内存默认实现：保持 T01~T11 领域回归可独立运行。 */
public class InMemoryTimeResourceStore implements TimeResourceStore {

    private final Map<String, Availability> availability = new ConcurrentHashMap<>();
    private final Map<SlotRecord.SlotKey, SlotRecord> locked = new ConcurrentHashMap<>();
    private final Set<String> releasedKeys = ConcurrentHashMap.newKeySet();

    @Override
    public Collection<Availability> availabilities() {
        return new ArrayList<>(availability.values());
    }

    @Override
    public Collection<SlotRecord> lockedSlots() {
        return new ArrayList<>(locked.values());
    }

    @Override
    public Set<String> releasedKeys() {
        return Set.copyOf(releasedKeys);
    }

    @Override
    public void saveAvailability(Availability a) {
        availability.put(a.availabilityId(), a);
    }

    @Override
    public void removeAvailability(String availabilityId) {
        availability.remove(availabilityId);
    }

    @Override
    public void saveSlots(List<SlotRecord> slots) {
        for (SlotRecord s : slots) locked.put(s.key(), s);
    }

    @Override
    public void release(Source sourceType, String visitId, String idempotencyKey) {
        for (String role : List.of("ELDER", "WORKER")) {
            locked.remove(new SlotRecord.SlotKey(sourceType, visitId, role));
        }
        releasedKeys.add(idempotencyKey);
    }
}
