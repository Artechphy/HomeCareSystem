package com.homecare.spi.agreement;

import com.homecare.spi.HomeCareModuleDescriptor;
import org.springframework.stereotype.Component;

/** M4 模块注册入口，供 /api/common/modules 平台概览聚合。 */
@Component
public class M4ModuleDescriptor implements HomeCareModuleDescriptor {
    public String id() { return "m4_contract"; }
    public String name() { return "长期合同与周期薪资"; }
    public String owner() { return "成员四"; }
    public String branch() { return "feat/m4-contract"; }
    public String apiPrefix() { return "/api/m4"; }
    public String mode() { return "LIVE"; }
    public String summary() { return "有限期合同全期排期、双方表决、变更/暂停/请假/解除/续约与固定月薪核算复核"; }
}
