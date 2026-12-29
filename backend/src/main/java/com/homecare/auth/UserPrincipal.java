package com.homecare.auth;

public record UserPrincipal(String userId, RoleCode role, UserStatus status) {}
