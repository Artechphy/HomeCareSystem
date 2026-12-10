package com.homecare.core.auth;

public record UserPrincipal(String userId, RoleCode role, UserStatus status) {}
