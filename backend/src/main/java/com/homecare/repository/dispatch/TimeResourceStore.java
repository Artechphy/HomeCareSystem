package com.homecare.repository.dispatch;

import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.domain.dispatch.Availability;
import com.homecare.domain.dispatch.SlotRecord;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 时间资源仓储（纯 Java 接口，不依赖 Spring / MyBatis）。
 *
 * <p>领域服务 {@code TimeResourceService} 只依赖本接口做 ADR-003 判定；
 * 默认实现为内存版（供 T01~T11 回归），Spring 装配注入 PostgreSQL 版。</p>
 */
public interface TimeResourceStore {

    /** 全部已发布的可接单时段。 */
    Collection<Availability> availabilities();

    /** 全部 LOCKED 占用（双方各一行）。 */
    Collection<SlotRecord> lockedSlots();

    /** 已释放、不可复活的 idempotencyKey（sourceType:visitId）。 */
    Set<String> releasedKeys();

    void saveAvailability(Availability availability);

    void removeAvailability(String availabilityId);

    /** 批次写入 LOCKED 占用；已存在且内容相同的 key 幂等跳过。 */
    void saveSlots(List<SlotRecord> slots);

    /** 释放一个发生项的双人占用并登记不可复活。 */
    void release(Source sourceType, String visitId, String idempotencyKey);
}
