package com.homecare.core.auth;

import java.util.List;

import static com.homecare.core.auth.PermissionCode.*;

public final class RolePermissionMatrix {
    private RolePermissionMatrix() {}

    public static List<PermissionCode> permissionsFor(RoleCode role) {
        return switch (role) {
            case ELDER -> List.of(M1_SERVICE_READ, M2_RESERVATION_CREATE, M3_WORKORDER_CONFIRM,
                    M4_CONTRACT_CONFIRM, SHARED_SETTLEMENT_READ);
            case WORKER -> List.of(M1_SERVICE_READ, M2_AVAILABILITY_WRITE, M3_WORKORDER_CHECKIN,
                    M4_CONTRACT_CONFIRM, SHARED_SETTLEMENT_READ);
            case ADMIN -> List.of(M1_SERVICE_READ, M1_SERVICE_WRITE, M1_USER_READ,
                    M3_EXCEPTION_RESOLVE, SHARED_SETTLEMENT_READ);
        };
    }

    public static boolean allows(RoleCode role, PermissionCode permission) {
        return permissionsFor(role).contains(permission);
    }
}
