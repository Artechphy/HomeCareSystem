package com.homecare.entity.fulfillment;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

/** 履约凭证，建单时同步初始化（m3_fulfillment_record）。 */
@TableName("m3_fulfillment_record")
public class M3FulfillmentRecordEntity {
    @TableId(value = "record_id", type = IdType.INPUT)
    public String recordId;
    public String orderId;
    public OffsetDateTime checkinAt;
    public OffsetDateTime checkoutAt;
    public Integer actualMinutes;
    public String summary;
    public OffsetDateTime confirmedAt;
}