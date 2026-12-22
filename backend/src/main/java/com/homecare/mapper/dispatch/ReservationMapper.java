package com.homecare.mapper.dispatch;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.dispatch.ReservationEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReservationMapper extends BaseMapper<ReservationEntity> {

    /** 提交防重：按老人 + 请求键查原预约。UNIQUE(elder_id, request_id)。 */
    @Select("""
            SELECT * FROM m2_reservation
            WHERE elder_id = #{elderId} AND request_id = #{requestId}
            """)
    ReservationEntity selectByRequest(@Param("elderId") String elderId, @Param("requestId") String requestId);

    /** 行锁：retry / cancel 前先锁定预约行，校验状态。 */
    @Select("""
            SELECT * FROM m2_reservation WHERE reservation_id = #{id} FOR UPDATE
            """)
    ReservationEntity lockById(@Param("id") String reservationId);

    @Select("""
            SELECT * FROM m2_reservation
            WHERE elder_id = #{elderId}
            ORDER BY created_at DESC
            """)
    List<ReservationEntity> selectByElder(@Param("elderId") String elderId);
}
