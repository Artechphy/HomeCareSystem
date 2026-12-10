package com.homecare.core;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.homecare")
@MapperScan("com.homecare.**.mapper")
public class HomeCareApplication {
    public static void main(String[] args) {
        SpringApplication.run(HomeCareApplication.class, args);
    }
}
