package com.homecare.mapper.agreement;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.agreement.M4OccurrenceEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface OccurrenceMapper extends BaseMapper<M4OccurrenceEntity> {

    @Insert("""
            INSERT INTO m4_occurrence(visit_id, contract_id, plan_id, service_date, status, order_id)
            VALUES (#{visitId}, #{contractId}, #{planId}, #{serviceDate}, #{status}, #{orderId})
            """)
    int insertOccurrence(M4OccurrenceEntity entity);

    @Select("SELECT * FROM m4_occurrence WHERE visit_id = #{visitId}")
    M4OccurrenceEntity selectByVisitId(@Param("visitId") String visitId);

    @Select("SELECT * FROM m4_occurrence WHERE contract_id = #{contractId} ORDER BY service_date ASC, visit_id ASC")
    List<M4OccurrenceEntity> selectByContract(@Param("contractId") String contractId);

    @Select("""
            SELECT * FROM m4_occurrence
            WHERE contract_id = #{contractId} AND service_date >= #{fromInclusive} AND service_date < #{toExclusive}
            ORDER BY service_date ASC, visit_id ASC
            """)
    List<M4OccurrenceEntity> selectBetween(@Param("contractId") String contractId,
                                           @Param("fromInclusive") LocalDate fromInclusive,
                                           @Param("toExclusive") LocalDate toExclusive);

    @Select("SELECT * FROM m4_occurrence WHERE plan_id = #{planId} ORDER BY service_date ASC")
    List<M4OccurrenceEntity> selectByPlan(@Param("planId") String planId);

    @Select("""
            SELECT * FROM m4_occurrence
            WHERE contract_id = #{contractId} AND service_date = #{serviceDate} AND status <> 'CANCELLED'
            ORDER BY visit_id ASC LIMIT 1
            """)
    M4OccurrenceEntity selectLiveOnDate(@Param("contractId") String contractId,
                                        @Param("serviceDate") LocalDate serviceDate);

    @Update("UPDATE m4_occurrence SET order_id = #{orderId} WHERE visit_id = #{visitId}")
    int updateOrderId(@Param("visitId") String visitId, @Param("orderId") String orderId);

    @Update("UPDATE m4_occurrence SET status = #{status} WHERE visit_id = #{visitId}")
    int updateStatus(@Param("visitId") String visitId, @Param("status") String status);

    @Select("SELECT * FROM m4_occurrence WHERE status = 'SCHEDULED' AND order_id IS NOT NULL ORDER BY service_date ASC, visit_id ASC")
    List<M4OccurrenceEntity> selectScheduledWithOrder();
}
