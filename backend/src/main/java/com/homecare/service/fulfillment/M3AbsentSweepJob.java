package com.homecare.service.fulfillment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时扫描过期未签到的待上门工单并登记 ABSENT 异常。
 * 默认关闭（homecare.m3.scheduler-enabled=true 时启用），避免测试或本地演示时钟被后台任务干扰。
 */
@Component
@ConditionalOnProperty(prefix = "homecare.m3", name = "scheduler-enabled", havingValue = "true")
public class M3AbsentSweepJob {
    private static final Logger log = LoggerFactory.getLogger(M3AbsentSweepJob.class);

    private final ExceptionService exceptionService;

    public M3AbsentSweepJob(ExceptionService exceptionService) {
        this.exceptionService = exceptionService;
    }

    @Scheduled(fixedDelayString = "${homecare.m3.absent-sweep-ms:60000}",
            initialDelayString = "${homecare.m3.absent-sweep-initial-ms:60000}")
    public void sweep() {
        try {
            int registered = exceptionService.sweepAbsent();
            if (registered > 0) {
                log.info("M3 缺勤扫描登记 {} 条 ABSENT 异常", registered);
            }
        } catch (Exception exception) {
            log.warn("M3 缺勤扫描失败：{}", exception.getClass().getSimpleName());
        }
    }
}