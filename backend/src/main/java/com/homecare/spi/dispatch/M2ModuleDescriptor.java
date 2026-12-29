package com.homecare.spi.dispatch;

import com.homecare.spi.HomeCareModuleDescriptor;
import org.springframework.stereotype.Component;

/** M2 模块注册入口，供 /api/common/modules 平台概览聚合。 */
@Component
public class M2ModuleDescriptor implements HomeCareModuleDescriptor {
    public String id() { return "m2_dispatch"; }
    public String name() { return "预约派单与时间窗口"; }
    public String owner() { return "成员二"; }
    public String branch() { return "feat/m2-dispatch"; }
    public String apiPrefix() { return "/api/m2"; }
    public String mode() { return "LIVE"; }
    public String summary() { return "双人时间锁、技能交集筛选、确定性派单、退单重派与按次结算"; }
}
