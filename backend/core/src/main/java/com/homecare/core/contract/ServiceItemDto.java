package com.homecare.core.contract;

import java.math.BigDecimal;

public record ServiceItemDto(String serviceId, String category, String name, int defaultDurationMin,
                             BigDecimal hourlyRate, boolean isActive, String description) {}
