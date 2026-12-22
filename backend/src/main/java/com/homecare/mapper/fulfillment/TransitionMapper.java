package com.homecare.mapper.fulfillment;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.fulfillment.M3TransitionEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface TransitionMapper extends BaseMapper<M3TransitionEntity> {
    @Insert("""
            INSERT INTO m3_transition (event_id, order_id, from_status, to_status, actor_id, reason, created_at)
            VALUES (#{eventId}, #{orderId}, #{fromStatus}, #{toStatus}, #{actorId}, #{reason}, #{createdAt})
            """)
    int append(M3TransitionEntity entity);

    @Select("""
            SELECT event_id, order_id, from_status, to_status, actor_id, reason, created_at
            FROM m3_transition WHERE order_id = #{orderId}
            ORDER BY created_at ASC, event_id ASC
            """)
    List<M3TransitionEntity> listByOrderId(@Param("orderId") String orderId);
}