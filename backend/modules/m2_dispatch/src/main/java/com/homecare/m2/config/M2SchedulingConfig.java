package com.homecare.m2.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 启用 M2 按次结算扫描定时任务。 */
@Configuration
@EnableScheduling
public class M2SchedulingConfig {
}
