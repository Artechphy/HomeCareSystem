package com.homecare.service.platform;

import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.common.api.PageResult;
import com.homecare.contract.SettlementRecordDto;
import com.homecare.contract.SettlementRecordDto.SettlementStatus;
import com.homecare.contract.SettlementRecordDto.SettlementType;
import com.homecare.contract.UserSummaryDto;
import com.homecare.contract.visit.SettlementQueryProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * M1 两轨账单统一只读聚合服务（ADR-002）。
 * 严禁跨模块直接 SQL UNION；注入各轨 SettlementQueryProvider，缺轨或重复返回 503，
 * 聚合端二次校验主体归属与 (settlementType, settlementId) 唯一性后按 createdAt 降序稳定分页。
 */
@Service
public class SettlementReadService {
    private static final Logger LOG = LoggerFactory.getLogger(SettlementReadService.class);

    private static final Comparator<SettlementRecordDto> STABLE_ORDER = Comparator
            .comparing((SettlementRecordDto r) -> r.createdAt().toInstant()).reversed()
            .thenComparing(r -> r.settlementType().name())
            .thenComparing(SettlementRecordDto::settlementId);

    private final List<SettlementQueryProvider> providers;
    private final UserDirectory users;

    public SettlementReadService(List<SettlementQueryProvider> providers, UserDirectory users) {
        this.providers = providers == null ? List.of() : List.copyOf(providers);
        this.users = users;
    }

    public PageResult<SettlementRecordDto> query(UserPrincipal principal, SettlementStatus status,
                                                 int page, int pageSize) {
        Map<SettlementType, SettlementQueryProvider> byType = resolveRequiredProviders();
        UserSummaryDto subject = users.requireSummary(principal.userId());

        record TrackKey(SettlementType type, String id) {}
        Map<TrackKey, SettlementRecordDto> merged = new LinkedHashMap<>();

        for (SettlementType expectedType : List.of(SettlementType.ONCE_ORDER, SettlementType.CONTRACT_PERIOD)) {
            SettlementQueryProvider provider = byType.get(expectedType);
            List<SettlementRecordDto> records;
            try {
                records = provider.visibleTo(subject);
            } catch (RuntimeException ex) {
                LOG.warn("Settlement provider {} failed for user {}: {}", expectedType, subject.userId(), ex.getMessage());
                throw M1Error.PROVIDER_UNAVAILABLE.exception();
            }
            if (records == null) {
                continue;
            }
            for (SettlementRecordDto record : records) {
                if (record == null || record.settlementType() != expectedType || record.settlementId() == null) {
                    LOG.warn("Settlement provider {} returned invalid record", expectedType);
                    throw M1Error.PROVIDER_UNAVAILABLE.exception();
                }
                if (!isVisibleTo(subject, record)) {
                    LOG.warn("Settlement provider {} leaked out-of-scope record {} for user {}",
                            expectedType, record.settlementId(), subject.userId());
                    continue;
                }
                TrackKey key = new TrackKey(record.settlementType(), record.settlementId());
                SettlementRecordDto previous = merged.putIfAbsent(key, record);
                if (previous != null && !previous.equals(record)) {
                    LOG.error("Conflicting duplicate settlement key ({}, {})", key.type(), key.id());
                    throw M1Error.PROVIDER_UNAVAILABLE.exception();
                }
            }
        }

        List<SettlementRecordDto> filtered = new ArrayList<>();
        for (SettlementRecordDto record : merged.values()) {
            if (status == null || record.status() == status) {
                filtered.add(record);
            }
        }
        filtered.sort(STABLE_ORDER);

        int total = filtered.size();
        int from = Math.min((page - 1) * pageSize, total);
        int to = Math.min(from + pageSize, total);
        return new PageResult<>(List.copyOf(filtered.subList(from, to)), total, page, pageSize);
    }

    private Map<SettlementType, SettlementQueryProvider> resolveRequiredProviders() {
        Map<SettlementType, SettlementQueryProvider> byType = new EnumMap<>(SettlementType.class);
        for (SettlementQueryProvider provider : providers) {
            if (provider == null || provider.type() == null) {
                throw M1Error.PROVIDER_UNAVAILABLE.exception();
            }
            if (byType.putIfAbsent(provider.type(), provider) != null) {
                LOG.error("Duplicate SettlementQueryProvider registered for type {}", provider.type());
                throw M1Error.PROVIDER_UNAVAILABLE.exception();
            }
        }
        if (!byType.containsKey(SettlementType.ONCE_ORDER)
                || !byType.containsKey(SettlementType.CONTRACT_PERIOD)) {
            LOG.warn("Incomplete settlement providers: present={}", byType.keySet());
            throw M1Error.PROVIDER_UNAVAILABLE.exception();
        }
        return byType;
    }

    private static boolean isVisibleTo(UserSummaryDto subject, SettlementRecordDto record) {
        if (subject.role() == RoleCode.ADMIN) {
            return true;
        }
        if (subject.role() == RoleCode.ELDER) {
            return subject.userId().equals(record.elderId());
        }
        if (subject.role() == RoleCode.WORKER) {
            return subject.userId().equals(record.workerId());
        }
        return false;
    }
}
