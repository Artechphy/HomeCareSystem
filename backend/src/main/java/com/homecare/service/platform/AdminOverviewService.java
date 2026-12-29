package com.homecare.service.platform;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserStatus;
import com.homecare.spi.ModuleRegistry;
import com.homecare.spi.ModuleRegistry.ModuleInfo;
import com.homecare.entity.platform.ServiceItemEntity;
import com.homecare.entity.platform.UserEntity;
import com.homecare.mapper.platform.ServiceItemMapper;
import com.homecare.mapper.platform.UserMapper;
import com.homecare.mapper.platform.WorkerSkillMapper;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static java.util.stream.Collectors.counting;
import static java.util.stream.Collectors.groupingBy;

@Service
public class AdminOverviewService {
    private final UserMapper users;
    private final ServiceItemMapper services;
    private final WorkerSkillMapper skills;
    private final ModuleRegistry modules;

    public AdminOverviewService(UserMapper users, ServiceItemMapper services, WorkerSkillMapper skills,
                                ModuleRegistry modules) {
        this.users = users;
        this.services = services;
        this.skills = skills;
        this.modules = modules;
    }

    public Overview overview() {
        var accounts = users.selectList(new QueryWrapper<UserEntity>().select("role", "status"));
        Map<RoleCode, StatusCounts> byRole = new EnumMap<>(RoleCode.class);
        for (RoleCode role : RoleCode.values()) {
            long total = accounts.stream().filter(user -> user.role == role).count();
            long active = accounts.stream().filter(user -> user.role == role && user.status == UserStatus.ACTIVE)
                    .count();
            byRole.put(role, new StatusCounts(total, active, total - active));
        }

        var catalog = services.selectList(new QueryWrapper<ServiceItemEntity>().select("service_id", "is_active")
                .orderByAsc("service_id"));
        long activeServices = catalog.stream().filter(service -> service.isActive).count();
        var serviceStats = new ServiceStats(catalog.size(), activeServices, catalog.size() - activeServices);

        var associations = skills.selectAll();
        var coverage = associations.stream().collect(groupingBy(skill -> skill.serviceId, counting()));
        long workersWithSkills = associations.stream().map(skill -> skill.workerId).distinct().count();
        var perService = catalog.stream()
                .map(service -> new ServiceCoverage(service.serviceId, coverage.getOrDefault(service.serviceId, 0L)))
                .toList();
        var skillStats = new SkillStats(associations.size(), workersWithSkills, perService);

        return new Overview(byRole, serviceStats, skillStats, modules.modules());
    }

    public record Overview(Map<RoleCode, StatusCounts> users, ServiceStats services,
                           SkillStats skills, List<ModuleInfo> modules) {}
    public record StatusCounts(long total, long active, long paused) {}
    public record ServiceStats(long total, long active, long inactive) {}
    public record SkillStats(long totalMappings, long workersWithSkills, List<ServiceCoverage> perService) {}
    public record ServiceCoverage(String serviceId, long workerCount) {}
}
