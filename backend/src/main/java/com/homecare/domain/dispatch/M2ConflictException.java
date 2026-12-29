package com.homecare.domain.dispatch;

import java.time.LocalDate;
import java.util.List;

/**
 * 时间资源冲突异常（12003），携带冲突日期与冲突角色（ELDER / WORKER / null），
 * 便于 M2 区分老人自冲突与劳务冲突，也便于 M4 在 PG 排他冲突回滚后准确透出冲突日期。
 */
public class M2ConflictException extends M2Exception {
    private final List<LocalDate> conflictDates;
    private final String conflictOwnerRole;

    public M2ConflictException(List<LocalDate> conflictDates, String conflictOwnerRole) {
        super(12003);
        this.conflictDates = conflictDates == null ? List.of() : List.copyOf(conflictDates);
        this.conflictOwnerRole = conflictOwnerRole;
    }

    public List<LocalDate> conflictDates() {
        return conflictDates;
    }

    public String conflictOwnerRole() {
        return conflictOwnerRole;
    }
}
