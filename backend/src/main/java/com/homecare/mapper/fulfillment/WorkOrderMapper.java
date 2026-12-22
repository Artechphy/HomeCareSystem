package com.homecare.mapper.fulfillment;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.fulfillment.M3WorkOrderEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface WorkOrderMapper extends BaseMapper<M3WorkOrderEntity> {
    @Select("SELECT * FROM m3_work_order WHERE idempotency_key = #{key}")
    M3WorkOrderEntity selectByKey(@Param("key") String key);

    @Select("SELECT * FROM m3_work_order WHERE source_type = #{sourceType} AND visit_id = #{visitId}")
    M3WorkOrderEntity selectBySourceVisit(@Param("sourceType") String sourceType, @Param("visitId") String visitId);

    @Select("SELECT * FROM m3_work_order WHERE source_type = #{sourceType} AND visit_id = #{visitId} FOR UPDATE")
    M3WorkOrderEntity lockBySourceVisit(@Param("sourceType") String sourceType, @Param("visitId") String visitId);

    @Select("""
            SELECT * FROM m3_work_order
            WHERE source_type = 'RESERVATION' AND source_id = #{sourceId} AND status <> 'CANCELLED'
            ORDER BY created_at ASC LIMIT 1
            """)
    M3WorkOrderEntity selectLiveReservation(@Param("sourceId") String sourceId);

    @Select("SELECT * FROM m3_work_order WHERE order_id = #{orderId} FOR UPDATE")
    M3WorkOrderEntity lockById(@Param("orderId") String orderId);

    @Insert("""
            INSERT INTO m3_work_order (order_id, source_type, source_id, visit_id, plan_id, idempotency_key,
                payload_hash, status, code_digest, code_expires_at, failed_attempts, created_at,
                elder_id, worker_id, service_date, start_time, end_time)
            VALUES (#{orderId}, #{sourceType}, #{sourceId}, #{visitId}, #{planId}, #{idempotencyKey},
                #{payloadHash}, #{status}, #{codeDigest}, #{codeExpiresAt}, #{failedAttempts}, #{createdAt},
                #{elderId}, #{workerId}, #{serviceDate}, #{startTime}, #{endTime})
            ON CONFLICT (idempotency_key) DO NOTHING
            """)
    int insertIdempotent(M3WorkOrderEntity entity);

    @Update("""
            UPDATE m3_work_order SET code_digest = #{digest}, code_expires_at = #{expiresAt}, failed_attempts = 0
            WHERE order_id = #{orderId}
            """)
    int updateCode(@Param("orderId") String orderId, @Param("digest") String digest,
                   @Param("expiresAt") OffsetDateTime expiresAt);

    @Update("""
            UPDATE m3_work_order
            SET failed_attempts = failed_attempts + 1,
                code_digest = CASE WHEN failed_attempts + 1 >= #{maxAttempts} THEN NULL ELSE code_digest END,
                code_expires_at = CASE WHEN failed_attempts + 1 >= #{maxAttempts} THEN NULL ELSE code_expires_at END
            WHERE order_id = #{orderId} AND code_digest IS NOT NULL
            """)
    int registerWrongCode(@Param("orderId") String orderId, @Param("maxAttempts") int maxAttempts);

    @Update("""
            UPDATE m3_work_order SET status = #{status}, code_digest = NULL, code_expires_at = NULL
            WHERE order_id = #{orderId}
            """)
    int updateStatus(@Param("orderId") String orderId, @Param("status") String status);

    @Update("""
            UPDATE m3_work_order SET status = 'IN_SERVICE', code_digest = NULL, code_expires_at = NULL, failed_attempts = 0
            WHERE order_id = #{orderId} AND status = 'PENDING_VISIT'
            """)
    int markInService(@Param("orderId") String orderId);

    @Select("""
            SELECT * FROM m3_work_order
            WHERE source_type = 'CONTRACT' AND source_id = #{contractId}
              AND service_date >= #{from} AND service_date < #{to}
            ORDER BY service_date ASC, order_id ASC
            """)
    List<M3WorkOrderEntity> selectContractBetween(@Param("contractId") String contractId,
                                                  @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Select("SELECT * FROM m3_work_order WHERE status = 'PENDING_VISIT' ORDER BY service_date ASC, start_time ASC, order_id ASC")
    List<M3WorkOrderEntity> selectPendingVisit();
}