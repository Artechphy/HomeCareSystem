package com.homecare.contract;

import com.homecare.auth.RoleCode;
import com.homecare.auth.UserStatus;

public record UserSummaryDto(String userId, RoleCode role, String name, UserStatus status) {}
