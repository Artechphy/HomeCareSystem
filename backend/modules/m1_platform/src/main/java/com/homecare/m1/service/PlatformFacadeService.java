package com.homecare.m1.service;

import com.homecare.core.auth.RoleCode;
import com.homecare.core.contract.M1PlatformFacade;
import com.homecare.core.contract.ServiceItemDto;
import com.homecare.core.contract.UserSummaryDto;
import com.homecare.m1.mapper.UserMapper;
import com.homecare.m1.mapper.WorkerSkillMapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class PlatformFacadeService implements M1PlatformFacade {
    private final UserDirectory users;
    private final UserMapper userMapper;
    private final CatalogService catalog;
    private final WorkerSkillMapper skills;

    public PlatformFacadeService(UserDirectory users, UserMapper userMapper,
                                 CatalogService catalog, WorkerSkillMapper skills) {
        this.users = users;
        this.userMapper = userMapper;
        this.catalog = catalog;
        this.skills = skills;
    }

    @Override
    public Optional<UserSummaryDto> findUserById(String userId) {
        return users.findById(userId).map(UserDirectory::summary);
    }

    @Override
    public UserSummaryDto requireUserWithRole(String userId, RoleCode expectedRole) {
        return UserDirectory.summary(UserDirectory.requireRole(users.require(userId), expectedRole));
    }

    @Override
    public Optional<ServiceItemDto> findServiceById(String serviceId) {
        return catalog.find(serviceId);
    }

    @Override
    public List<ServiceItemDto> listActiveServices(String category) {
        return catalog.listActive(category);
    }

    @Override
    public List<String> listWorkerSkillIds(String workerId) {
        return skills.selectServiceIds(workerId);
    }

    @Override
    public List<UserSummaryDto> listActiveWorkersByServiceId(String serviceId) {
        return userMapper.selectActiveWorkers(serviceId).stream().map(UserDirectory::summary).toList();
    }
}
