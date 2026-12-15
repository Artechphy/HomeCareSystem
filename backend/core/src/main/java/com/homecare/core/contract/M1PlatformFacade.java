package com.homecare.core.contract;

import com.homecare.core.auth.RoleCode;
import java.util.List;
import java.util.Optional;

public interface M1PlatformFacade {
    Optional<UserSummaryDto> findUserById(String userId);
    UserSummaryDto requireUserWithRole(String userId, RoleCode expectedRole);
    Optional<ServiceItemDto> findServiceById(String serviceId);
    List<ServiceItemDto> listActiveServices(String category);
    List<String> listWorkerSkillIds(String workerId);
    List<UserSummaryDto> listActiveWorkersByServiceId(String serviceId);
}
