package com.homecare.mapper.dispatch;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.dispatch.AssignmentEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface AssignmentMapper extends BaseMapper<AssignmentEntity> {

    @Select("""
            SELECT * FROM m2_assignment
            WHERE reservation_id = #{reservationId}
            ORDER BY created_at
            """)
    List<AssignmentEntity> selectByReservation(@Param("reservationId") String reservationId);

    /** 当前有效指派（ACTIVE/FINISHED， uk_m2_current 保证至多一条）。 */
    @Select("""
            SELECT * FROM m2_assignment
            WHERE reservation_id = #{reservationId} AND status IN ('ACTIVE','FINISHED')
            LIMIT 1
            """)
    AssignmentEntity selectCurrent(@Param("reservationId") String reservationId);

    @Select("SELECT * FROM m2_assignment WHERE assignment_id = #{id} FOR UPDATE")
    AssignmentEntity lockById(@Param("id") String assignmentId);

    /** 结束一条指派（退单/取消/完结），独立留痕不覆盖。 */
    @Update("""
            UPDATE m2_assignment
            SET status = #{status}, ended_at = now(), end_reason = #{reason}
            WHERE assignment_id = #{id} AND status = 'ACTIVE'
            """)
    int endAssignment(@Param("id") String assignmentId, @Param("status") String status,
                      @Param("reason") String reason);

    /** 待结算扫描：非取消、未生成工单结算的 FINISHED/ACTIVE 指派。 */
    @Select("""
            SELECT * FROM m2_assignment
            WHERE status IN ('ACTIVE','FINISHED') AND order_id IS NOT NULL
            ORDER BY created_at
            """)
    List<AssignmentEntity> selectSettlementCandidates();

    /** 回填 M3 工单号。 */
    @Update("UPDATE m2_assignment SET order_id = #{orderId} WHERE assignment_id = #{id}")
    int updateOrderId(@Param("id") String assignmentId, @Param("orderId") String orderId);

    /** 结束后清空工作态工单号（指派留痕保留）。 */
    @Update("UPDATE m2_assignment SET order_id = NULL WHERE assignment_id = #{id}")
    int clearOrderId(@Param("id") String assignmentId);

    /** 数据库中已使用过的最大 ID 序号，供 Ids 在启动时推进序列。 */
    @Select("""
            SELECT max(n) FROM (
              SELECT CAST(substring(reservation_id FROM 3) AS bigint) AS n
                FROM m2_reservation WHERE reservation_id ~ '^R-[0-9]+$'
              UNION ALL
              SELECT CAST(substring(assignment_id FROM 3) AS bigint)
                FROM m2_assignment WHERE assignment_id ~ '^A-[0-9]+$'
              UNION ALL
              SELECT CAST(substring(settlement_id FROM 3) AS bigint)
                FROM m2_once_settlement WHERE settlement_id ~ '^B-[0-9]+$'
              UNION ALL
              SELECT CAST(substring(availability_id FROM 4) AS bigint)
                FROM m2_availability WHERE availability_id ~ '^AV-[0-9]+$'
            ) t
            """)
    Long selectMaxIdSequence();

    /** 数据库中已使用的最大工单序号，供 M3 内存工单替身启动时推进编号。 */
    @Select("""
            SELECT max(CAST(substring(order_id FROM 4) AS bigint))
            FROM m2_assignment WHERE order_id ~ '^MO-[0-9]+$'
            """)
    Long selectMaxOrderSequence();
}
