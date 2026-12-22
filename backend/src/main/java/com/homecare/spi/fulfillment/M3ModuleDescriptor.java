package com.homecare.spi.fulfillment;

import com.homecare.spi.HomeCareModuleDescriptor;
import org.springframework.stereotype.Component;

@Component
public class M3ModuleDescriptor implements HomeCareModuleDescriptor {
    public String id() { return "m3_fulfillment"; }
    public String name() { return "服务双方的履约设计"; }
    public String owner() { return "成员三"; }
    public String branch() { return "feat/m3-fulfillment"; }
    public String apiPrefix() { return "/api/m3"; }
    public String mode() { return "LIVE"; }
    public String summary() { return "统一工单、服务码签到签退、履约凭证、异常裁决与履约查询"; }
}