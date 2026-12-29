package com.homecare.mapper.fulfillment;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.fulfillment.M3FulfillmentRecordEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;

@Mapper
public interface FulfillmentRecordMapper extends BaseMapper<M3FulfillmentRecordEntity> {
    @Select("SELECT * FROM m3_fulfillment_record WHERE order_id = #{orderId}")
    M3FulfillmentRecordEntity selectByOrderId(@Param("orderId") String orderId);

    @Update("UPDATE m3_fulfillment_record SET checkin_at = #{at} WHERE order_id = #{orderId}")
    int markCheckin(@Param("orderId") String orderId, @Param("at") OffsetDateTime at);

    @Update("""
            UPDATE m3_fulfillment_record SET checkout_at = #{at}, actual_minutes = #{minutes}, summary = #{summary}
            WHERE order_id = #{orderId}
            """)
    int markCheckout(@Param("orderId") String orderId, @Param("at") OffsetDateTime at,
                     @Param("minutes") int minutes, @Param("summary") String summary);

    @Update("UPDATE m3_fulfillment_record SET confirmed_at = #{at} WHERE order_id = #{orderId}")
    int markConfirmed(@Param("orderId") String orderId, @Param("at") OffsetDateTime at);
}