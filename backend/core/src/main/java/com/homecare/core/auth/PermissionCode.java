package com.homecare.core.auth;

import com.fasterxml.jackson.annotation.JsonValue;

public enum PermissionCode {
    M1_SERVICE_READ("m1:service:read"),
    M1_SERVICE_WRITE("m1:service:write"),
    M1_USER_READ("m1:user:read"),
    M2_RESERVATION_CREATE("m2:reservation:create"),
    M2_AVAILABILITY_WRITE("m2:availability:write"),
    M3_WORKORDER_CHECKIN("m3:workorder:checkin"),
    M3_WORKORDER_CONFIRM("m3:workorder:confirm"),
    M3_EXCEPTION_RESOLVE("m3:exception:resolve"),
    M4_CONTRACT_CONFIRM("m4:contract:confirm"),
    SHARED_SETTLEMENT_READ("shared:settlement:read");

    private final String code;

    PermissionCode(String code) {
        this.code = code;
    }

    @JsonValue
    public String code() {
        return code;
    }
}
