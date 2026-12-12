package com.homecare.core.contract;

import com.homecare.core.auth.RoleCode;
import com.homecare.core.auth.UserStatus;

public record UserSummaryDto(String userId, RoleCode role, String name, UserStatus status) {}
