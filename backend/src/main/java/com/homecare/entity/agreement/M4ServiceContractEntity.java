package com.homecare.entity.agreement;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** 固定双方的有限期合同（m4_service_contract）。 */
@TableName("m4_service_contract")
public class M4ServiceContractEntity {
    @TableId(value = "contract_id", type = IdType.INPUT)
    public String contractId;
    public String elderId;
    public String workerId;
    public String initiatorId;
    public String requestId;
    public String status;
    public LocalDate startDate;
    public LocalDate endDate;
    public String renewedFrom;
    public OffsetDateTime createdAt;
}
