package com.homecare.service.platform;

import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.contract.ServiceItemDto;
import com.homecare.entity.platform.UserEntity;
import com.homecare.mapper.platform.UserMapper;
import com.homecare.mapper.platform.WorkerProfileMapper;
import com.homecare.mapper.platform.WorkerSkillMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class WorkerSkillsService {
    private final UserDirectory users;
    private final UserMapper userMapper;
    private final WorkerProfileMapper workerProfiles;
    private final WorkerSkillMapper skills;
    private final CatalogService catalog;

    public WorkerSkillsService(UserDirectory users, UserMapper userMapper, WorkerProfileMapper workerProfiles,
                               WorkerSkillMapper skills, CatalogService catalog) {
        this.users = users;
        this.userMapper = userMapper;
        this.workerProfiles = workerProfiles;
        this.skills = skills;
        this.catalog = catalog;
    }

    public SkillsView read(UserPrincipal current, String workerId) {
        UserDirectory.requireSelfOrAdmin(current, workerId);
        UserDirectory.requireRole(users.require(workerId), RoleCode.WORKER);
        List<String> serviceIds = skills.selectServiceIds(workerId);
        return new SkillsView(workerId, serviceIds, catalog.listByIds(serviceIds));
    }

    @Transactional
    public SkillsView replace(UserPrincipal current, String workerId, List<String> requestedIds) {
        UserDirectory.requireSelfOrAdmin(current, workerId);
        // Varying skill sets share the same parent row, including when the old set is empty.
        UserEntity target = userMapper.lockById(workerId);
        if (target == null) {
            throw M1Error.USER_NOT_FOUND.exception();
        }
        UserDirectory.requireRole(target, RoleCode.WORKER);

        if (requestedIds.stream().anyMatch(id -> id == null || id.isBlank() || id.length() > 32)) {
            throw M1Error.INVALID_SKILL.exception();
        }
        List<String> ids = requestedIds.stream().distinct().sorted().toList();
        List<ServiceItemDto> items = catalog.listByIds(ids);
        if (items.size() != ids.size()) {
            throw M1Error.INVALID_SKILL.exception();
        }
        if (items.stream().anyMatch(item -> !item.isActive())) {
            throw M1Error.SERVICE_INACTIVE.exception();
        }
        workerProfiles.ensureExists(workerId);
        skills.deleteByWorker(workerId);
        if (!ids.isEmpty()) {
            skills.insertAll(workerId, ids);
        }
        return new SkillsView(workerId, ids, items);
    }

    public record SkillsView(String workerId, List<String> serviceIds, List<ServiceItemDto> serviceItems) {}
}
