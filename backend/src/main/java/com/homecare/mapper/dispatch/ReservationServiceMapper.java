package com.homecare.mapper.dispatch;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.dispatch.ReservationServiceEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReservationServiceMapper extends BaseMapper<ReservationServiceEntity> {

    @Select("""
            SELECT * FROM m2_reservation_service
            WHERE reservation_id = #{reservationId}
            ORDER BY service_id
            """)
    List<ReservationServiceEntity> selectByReservation(@Param("reservationId") String reservationId);

    /** 写入服务时长与锁定时薪快照（联合主键，不使用 MP 主键生成）。 */
    @Insert("""
            INSERT INTO m2_reservation_service(reservation_id, service_id, minutes, hourly_rate)
            VALUES (#{reservationId}, #{serviceId}, #{minutes}, #{hourlyRate})
            """)
    int insertSnapshot(ReservationServiceEntity entity);
}
