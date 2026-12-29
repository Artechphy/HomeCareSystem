package com.homecare.service.platform;

import com.homecare.common.api.BusinessException;
import org.springframework.http.HttpStatus;

public enum M1Error {
    BAD_CREDENTIALS(11001, HttpStatus.UNAUTHORIZED, "账号或密码错误"),
    USER_NOT_FOUND(11002, HttpStatus.NOT_FOUND, "用户不存在"),
    USER_CONFLICT(11003, HttpStatus.CONFLICT, "手机号或用户标识已存在"),
    SERVICE_NOT_FOUND(11004, HttpStatus.NOT_FOUND, "服务项目不存在"),
    SERVICE_INACTIVE(11005, HttpStatus.BAD_REQUEST, "服务项目已下架"),
    ROLE_MISMATCH(11006, HttpStatus.BAD_REQUEST, "用户角色与操作或档案类型不匹配"),
    INVALID_SKILL(11007, HttpStatus.BAD_REQUEST, "存在无效的服务项目 ID，无法保存劳务技能"),
    SELF_PAUSE(11008, HttpStatus.BAD_REQUEST, "管理员不可暂停当前登录的本人账号"),
    CONTACT_INCOMPLETE(11009, HttpStatus.CONFLICT, "老人上门资料不完整，请先补齐住址与联系方式"),
    PROVIDER_UNAVAILABLE(10500, HttpStatus.SERVICE_UNAVAILABLE, "关联模块暂不可用，请稍后重试");

    private final int code;
    private final HttpStatus status;
    private final String message;

    M1Error(int code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }

    public BusinessException exception() {
        return new BusinessException(code, status, message);
    }
}
