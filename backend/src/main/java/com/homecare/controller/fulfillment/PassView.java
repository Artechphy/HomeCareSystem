package com.homecare.controller.fulfillment;

import java.time.OffsetDateTime;

/** 服务码签发结果，对应 OpenAPI Pass；明文仅在本次响应出现。 */
public record PassView(String code, OffsetDateTime expiresAt) {
}