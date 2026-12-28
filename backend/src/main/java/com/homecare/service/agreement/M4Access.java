package com.homecare.service.agreement;

import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.entity.agreement.M4ServiceContractEntity;

/** M4 访问控制：三角色可读，仅合同双方可表决/提议，平台管理员只读与复核。 */
public final class M4Access {
    private M4Access() { }

    public static boolean isParty(UserPrincipal principal, M4ServiceContractEntity contract) {
        if (principal == null || contract == null) {
            return false;
        }
        return principal.userId().equals(contract.elderId) || principal.userId().equals(contract.workerId);
    }

    public static boolean isParty(UserPrincipal principal, String elderId, String workerId) {
        return principal != null && (principal.userId().equals(elderId) || principal.userId().equals(workerId));
    }

    /** 合同详情/排期/变更/账单：ADMIN 全部可读，其余仅合同双方；否则 403。 */
    public static void requireVisible(UserPrincipal principal, M4ServiceContractEntity contract) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        if (principal.role() == RoleCode.ADMIN) {
            return;
        }
        if (principal.role() != RoleCode.ELDER && principal.role() != RoleCode.WORKER || !isParty(principal, contract)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    /** 签约/变更/表决：只有合同双方本人可操作，平台管理员与其他账号一律 403。 */
    public static void requireParty(UserPrincipal principal, M4ServiceContractEntity contract) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        if ((principal.role() != RoleCode.ELDER && principal.role() != RoleCode.WORKER) || !isParty(principal, contract)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }
}
