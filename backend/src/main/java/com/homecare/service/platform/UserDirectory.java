package com.homecare.service.platform;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.common.api.PageResult;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserAuthLookup;
import com.homecare.auth.UserPrincipal;
import com.homecare.auth.UserStatus;
import com.homecare.contract.UserSummaryDto;
import com.homecare.entity.platform.ElderProfileEntity;
import com.homecare.entity.platform.UserEntity;
import com.homecare.entity.platform.WorkerProfileEntity;
import com.homecare.mapper.platform.ElderProfileMapper;
import com.homecare.mapper.platform.UserMapper;
import com.homecare.mapper.platform.WorkerProfileMapper;
import com.homecare.mapper.platform.WorkerSkillMapper;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Service
public class UserDirectory implements UserAuthLookup {
    private final UserMapper users;
    private final ElderProfileMapper elders;
    private final WorkerProfileMapper workers;
    private final WorkerSkillMapper skills;

    public UserDirectory(UserMapper users, ElderProfileMapper elders, WorkerProfileMapper workers,
                         WorkerSkillMapper skills) {
        this.users = users;
        this.elders = elders;
        this.workers = workers;
        this.skills = skills;
    }

    @Override
    public Optional<UserPrincipal> findPrincipalById(String userId) {
        return findById(userId).map(user -> new UserPrincipal(user.userId, user.role, user.status));
    }

    Optional<UserEntity> findById(String userId) {
        return Optional.ofNullable(users.selectById(userId));
    }

    Optional<UserEntity> findByPhone(String phone) {
        return Optional.ofNullable(users.selectOne(new QueryWrapper<UserEntity>().eq("phone", phone)));
    }

    UserEntity require(String userId) {
        return findById(userId).orElseThrow(M1Error.USER_NOT_FOUND::exception);
    }

    UserSummaryDto requireSummary(String userId) {
        return summary(require(userId));
    }

    /** 仅提取受限上门联系字段（电话与住址），绝不向外暴露整份老人档案。 */
    com.homecare.contract.visit.VisitTypes.Contact readElderContact(String elderId) {
        UserEntity user = require(elderId);
        requireRole(user, RoleCode.ELDER);
        ElderProfileEntity elder = elders.selectById(user.userId);
        String phone = user.phone == null ? "" : user.phone.trim();
        String address = (elder == null || elder.address == null) ? "" : elder.address.trim();
        return new com.homecare.contract.visit.VisitTypes.Contact(phone, address);
    }

    public PageResult<UserSummaryDto> list(RoleCode role, UserStatus status, int page, int pageSize) {
        var query = new QueryWrapper<UserEntity>()
                .eq(role != null, "role", role)
                .eq(status != null, "status", status)
                .orderByAsc("user_id");
        return PageResult.from(users.selectPage(new Page<>(page, pageSize), query), UserDirectory::summary);
    }

    public UserProfile readProfile(UserPrincipal current, String userId) {
        requireSelfOrAdmin(current, userId);
        return profile(require(userId));
    }

    UserProfile profile(UserEntity user) {
        ElderProfileEntity elder = user.role == RoleCode.ELDER ? elders.selectById(user.userId) : null;
        WorkerProfileEntity worker = user.role == RoleCode.WORKER ? workers.selectById(user.userId) : null;
        List<String> serviceIds = user.role == RoleCode.WORKER ? skills.selectServiceIds(user.userId) : null;
        return new UserProfile(user.userId, user.role, user.name, user.phone, user.status,
                elder == null ? null : elder.age,
                elder == null ? null : elder.address,
                elder == null ? null : elder.emergencyNote,
                serviceIds,
                worker == null ? null : worker.rating,
                worker == null ? null : worker.completedOrders,
                worker == null ? null : worker.availableSummary);
    }

    @Transactional
    public UserProfile updateProfile(UserPrincipal current, ProfileInput input) {
        UserEntity user = require(current.userId());
        switch (user.role) {
            case ELDER -> {
                if (input.availableSummary() != null) {
                    throw M1Error.ROLE_MISMATCH.exception();
                }
                ElderProfileEntity elder = new ElderProfileEntity();
                elder.userId = user.userId;
                elder.age = input.age();
                elder.address = input.address();
                elder.emergencyNote = input.emergencyNote();
                elders.upsert(elder);
            }
            case WORKER -> {
                if (input.age() != null || input.address() != null || input.emergencyNote() != null) {
                    throw M1Error.ROLE_MISMATCH.exception();
                }
                workers.upsertSummary(user.userId, input.availableSummary());
            }
            case ADMIN -> throw M1Error.ROLE_MISMATCH.exception();
        }
        return profile(user);
    }

    @Transactional
    public UserSummaryDto setStatus(UserPrincipal current, String userId, UserStatus status) {
        if (current.userId().equals(userId) && status == UserStatus.PAUSED) {
            throw M1Error.SELF_PAUSE.exception();
        }
        int changed = users.update(null, new UpdateWrapper<UserEntity>()
                .eq("user_id", userId).set("status", status.name()));
        if (changed == 0) {
            throw M1Error.USER_NOT_FOUND.exception();
        }
        return summary(require(userId));
    }

    static UserEntity requireRole(UserEntity user, RoleCode expected) {
        if (user.role != expected) {
            throw M1Error.ROLE_MISMATCH.exception();
        }
        return user;
    }

    static void requireSelfOrAdmin(UserPrincipal current, String subjectId) {
        if (current.role() != RoleCode.ADMIN && !current.userId().equals(subjectId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    static UserSummaryDto summary(UserEntity user) {
        return new UserSummaryDto(user.userId, user.role, user.name, user.status);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record UserProfile(String userId, RoleCode role, String name, String phone, UserStatus status,
                              Integer age, String address, String emergencyNote, List<String> skills,
                              BigDecimal rating, Integer completedOrders, String availableSummary) {}

    public record ProfileInput(@Min(0) @Max(32767) Integer age, @Size(max = 255) String address,
                               String emergencyNote, String availableSummary) {}
}
