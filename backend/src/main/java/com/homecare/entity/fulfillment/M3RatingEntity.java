package com.homecare.entity.fulfillment;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

/** 完成后每单一次评价（m3_rating）。 */
@TableName("m3_rating")
public class M3RatingEntity {
    @TableId(value = "order_id", type = IdType.INPUT)
    public String orderId;
    public Integer rating;
    public String comment;
    public OffsetDateTime createdAt;
}