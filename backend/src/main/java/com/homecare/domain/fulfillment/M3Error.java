package com.homecare.domain.fulfillment;

import com.homecare.common.api.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * M3 履约模块业务错误码（13000-13999），与共享规范 docs/contracts/shared/shared-contract.md 一致。
 */
public enum M3Error {
    ORDER_NOT_FOUND(13001, HttpStatus.NOT_FOUND, "工单不存在"),
    CASE_NOT_FOUND(13001, HttpStatus.NOT_FOUND, "异常单不存在"),
    FORBIDDEN_PARTY(13002, HttpStatus.FORBIDDEN, "非工单参与方或未被指派该工单"),
    DUPLICATE_CHECK(13003, HttpStatus.CONFLICT, "已签到或已签退，请刷新原状态"),
    INVALID_CODE(13004, HttpStatus.BAD_REQUEST, "服务码无效或已失效"),
    SOURCE_MISMATCH(13005, HttpStatus.CONFLICT, "来源、内容或时间锁校验不通过"),
    OUT_OF_WINDOW(13006, HttpStatus.CONFLICT, "当前不在允许操作的时间范围内"),
    ILLEGAL_TRANSITION(13007, HttpStatus.CONFLICT, "当前工单状态不允许该操作"),
    EVIDENCE_INCOMPLETE(13007, HttpStatus.CONFLICT, "缺少完整签到签退凭证，不能退回待确认"),
    DUPLICATE_RATING(13008, HttpStatus.CONFLICT, "该工单已评价，保留首次评价结果"),
    PAYLOAD_CONFLICT(13009, HttpStatus.CONFLICT, "幂等键载荷冲突或已存在重复有效工单");

    private final int code;
    private final HttpStatus status;
    private final String message;

    M3Error(int code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }

    public int code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }

    public BusinessException exception() {
        return new BusinessException(code, status, message);
    }
}