package com.homecare.entity.agreement;

import com.baomidou.mybatisplus.annotation.TableName;

/** 按版本保存约定的服务分钟数（m4_contract_service）。 */
@TableName("m4_contract_service")
public class M4ContractServiceEntity {
    public String planId;
    public String serviceId;
    public Integer minutes;
}
