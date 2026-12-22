package com.homecare.auth;

import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;

import java.util.Optional;

public final class AuthContext {
    private static final ThreadLocal<UserPrincipal> CURRENT = new ThreadLocal<>();

    private AuthContext() {}

    static void set(UserPrincipal principal) {
        CURRENT.set(principal);
    }

    public static Optional<UserPrincipal> currentUser() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static UserPrincipal requireCurrentUser() {
        return currentUser().orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
    }

    public static void clear() {
        CURRENT.remove();
    }
}
