package com.homecare.spi.platform;

import com.homecare.spi.HomeCareModuleDescriptor;
import org.springframework.stereotype.Component;

@Component
public class M1ModuleDescriptor implements HomeCareModuleDescriptor {
    public String id() { return "m1_platform"; }
    public String name() { return "平台框架"; }
    public String owner() { return "成员一"; }
    public String branch() { return "feat/m1-platform"; }
    public String apiPrefix() { return "/api/m1"; }
    public String mode() { return "LIVE"; }
    public String summary() { return "三端身份权限、服务目录与平台管理"; }
}
