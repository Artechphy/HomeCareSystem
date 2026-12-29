package com.homecare.service.platform;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.common.api.PageResult;
import com.homecare.contract.ServiceItemDto;
import com.homecare.entity.platform.ServiceItemEntity;
import com.homecare.mapper.platform.ServiceItemMapper;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class CatalogService {
    private static final Set<String> CATEGORIES = Set.of("保洁整理", "衣物洗护", "居家做饭", "日常协助");

    private final ServiceItemMapper services;

    public CatalogService(ServiceItemMapper services) {
        this.services = services;
    }

    Optional<ServiceItemDto> find(String serviceId) {
        return Optional.ofNullable(services.selectById(serviceId)).map(CatalogService::dto);
    }

    public ServiceItemDto require(String serviceId) {
        return find(serviceId).orElseThrow(M1Error.SERVICE_NOT_FOUND::exception);
    }

    public PageResult<ServiceItemDto> list(String category, Boolean active, String keyword, int page, int pageSize) {
        var query = filter(category, active);
        if (keyword != null && !keyword.isBlank()) {
            query.and(group -> group.like("name", keyword).or().like("description", keyword));
        }
        return PageResult.from(services.selectPage(new Page<>(page, pageSize), query), CatalogService::dto);
    }

    List<ServiceItemDto> listActive(String category) {
        return services.selectList(filter(category, true)).stream().map(CatalogService::dto).toList();
    }

    List<ServiceItemDto> listByIds(List<String> serviceIds) {
        if (serviceIds.isEmpty()) {
            return List.of();
        }
        return services.selectBatchIds(serviceIds).stream().map(CatalogService::dto)
                .sorted(Comparator.comparing(ServiceItemDto::serviceId)).toList();
    }

    @Transactional
    public ServiceItemDto create(ServiceInput input) {
        validateCategory(input.category());
        ServiceItemEntity service = new ServiceItemEntity();
        service.serviceId = String.format(Locale.ROOT, "SVC-%02d", services.nextServiceNumber());
        service.category = input.category();
        service.name = input.name();
        service.defaultDurationMin = input.defaultDurationMin();
        service.hourlyRate = input.hourlyRate();
        service.description = input.description();
        service.isActive = true;
        services.insert(service);
        return require(service.serviceId);
    }

    @Transactional
    public ServiceItemDto update(String serviceId, ServiceInput input) {
        validateCategory(input.category());
        int changed = services.update(null, new UpdateWrapper<ServiceItemEntity>()
                .eq("service_id", serviceId)
                .set("category", input.category())
                .set("name", input.name())
                .set("default_duration_min", input.defaultDurationMin())
                .set("hourly_rate", input.hourlyRate())
                .set("description", input.description()));
        return afterUpdate(serviceId, changed);
    }

    @Transactional
    public ServiceItemDto setActive(String serviceId, boolean active) {
        int changed = services.update(null, new UpdateWrapper<ServiceItemEntity>()
                .eq("service_id", serviceId).set("is_active", active));
        return afterUpdate(serviceId, changed);
    }

    private ServiceItemDto afterUpdate(String serviceId, int changed) {
        if (changed == 0) {
            throw M1Error.SERVICE_NOT_FOUND.exception();
        }
        return require(serviceId);
    }

    private static QueryWrapper<ServiceItemEntity> filter(String category, Boolean active) {
        if (category != null) {
            validateCategory(category);
        }
        return new QueryWrapper<ServiceItemEntity>()
                .eq(category != null, "category", category)
                .eq(active != null, "is_active", active)
                .orderByAsc("service_id");
    }

    private static void validateCategory(String category) {
        if (!CATEGORIES.contains(category)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    private static ServiceItemDto dto(ServiceItemEntity service) {
        return new ServiceItemDto(service.serviceId, service.category, service.name, service.defaultDurationMin,
                service.hourlyRate, service.isActive, service.description);
    }

    public record ServiceInput(@NotBlank @Size(max = 32) String category,
                               @NotBlank @Size(max = 64) String name,
                               @NotNull @Positive Integer defaultDurationMin,
                               @NotNull @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal hourlyRate,
                               @NotBlank String description) {}
}
