package com.homecare.config.fulfillment;

import com.homecare.domain.fulfillment.ServiceCodeCodec;
import com.homecare.domain.fulfillment.Times;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/**
 * M3 基础装配：
 * - Clock 注入上海时区系统时钟（测试用 @Primary Clock 替换为可控时钟）；
 * - ServiceCodeCodec 读取 HOMECARE_M3_CODE_SECRET / homecare.m3.code-secret，未配置时启动随机生成（重启后旧码失效）；
 * - @EnableScheduling 为缺勤扫描提供调度基础，任务本身由 homecare.m3.scheduler-enabled 控制启用。
 */
@Configuration
@EnableScheduling
public class M3Configuration {
    private static final Logger log = LoggerFactory.getLogger(M3Configuration.class);

    @Bean
    public Clock m3Clock() {
        return Clock.system(Times.ZONE);
    }

    @Bean
    public ServiceCodeCodec m3ServiceCodeCodec(@Value("${homecare.m3.code-secret:}") String secret) {
        if (secret == null || secret.isBlank()) {
            log.warn("homecare.m3.code-secret 未配置，服务码签名密钥使用进程内随机值；重启后已签发服务码失效。生产/联调请设置 HOMECARE_M3_CODE_SECRET（至少 16 字节）。");
        }
        return new ServiceCodeCodec(secret);
    }
}