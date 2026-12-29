package com.homecare.service.agreement;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * M4 每日上海零点任务：默认关闭（homecare.m4.scheduler-enabled=true 时启用），
 * 避免测试或本地演示时钟被后台任务干扰；任务本身幂等，可在启用后重复执行。
 */
@Component
@ConditionalOnProperty(prefix = "homecare.m4", name = "scheduler-enabled", havingValue = "true")
public class M4MaintenanceJob {
    private static final Logger log = LoggerFactory.getLogger(M4MaintenanceJob.class);

    private final MaintenanceService maintenance;

    public M4MaintenanceJob(MaintenanceService maintenance) {
        this.maintenance = maintenance;
    }

    @Scheduled(cron = "${homecare.m4.daily-cron:0 0 0 * * *}", zone = "Asia/Shanghai")
    public void daily() {
        try {
            maintenance.runDaily();
        } catch (Exception exception) {
            log.warn("M4 每日维护任务失败：{}", exception.getClass().getSimpleName());
        }
    }
}
