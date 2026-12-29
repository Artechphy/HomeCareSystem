package com.homecare.mapper.agreement;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.agreement.M4PeriodSettlementEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;

@Mapper
public interface SettlementMapper extends BaseMapper<M4PeriodSettlementEntity> {

    @Insert("""
            INSERT INTO m4_period_settlement(contract_id, elder_id, worker_id, settlement_id, period_label,
                amount, status, created_at, base_amount, period_start, period_end, differences)
            VALUES (#{contractId}, #{elderId}, #{workerId}, #{settlementId}, #{periodLabel},
                #{amount}, #{status}, #{createdAt}, #{baseAmount}, #{periodStart}, #{periodEnd},
                CAST(#{differences} AS jsonb))
            """)
    int insertSettlement(M4PeriodSettlementEntity entity);

    @Select("SELECT * FROM m4_period_settlement WHERE settlement_id = #{settlementId}")
    M4PeriodSettlementEntity selectBySettlementId(@Param("settlementId") String settlementId);

    @Select("SELECT * FROM m4_period_settlement WHERE settlement_id = #{settlementId} FOR UPDATE")
    M4PeriodSettlementEntity lockBySettlementId(@Param("settlementId") String settlementId);

    @Select("""
            SELECT * FROM m4_period_settlement
            WHERE contract_id = #{contractId} AND period_start = #{periodStart}
              AND period_end = #{periodEnd}
            """)
    M4PeriodSettlementEntity selectByPeriod(@Param("contractId") String contractId,
                                            @Param("periodStart") LocalDate periodStart,
                                            @Param("periodEnd") LocalDate periodEnd);

    @Select("""
            SELECT * FROM m4_period_settlement
            WHERE contract_id = #{contractId} AND period_start = #{periodStart}
              AND period_end = #{periodEnd} FOR UPDATE
            """)
    M4PeriodSettlementEntity lockByPeriod(@Param("contractId") String contractId,
                                          @Param("periodStart") LocalDate periodStart,
                                          @Param("periodEnd") LocalDate periodEnd);

    @Update("""
            UPDATE m4_period_settlement
            SET amount = #{amount}, status = #{status}, differences = CAST(#{differences} AS jsonb)
            WHERE settlement_id = #{settlementId}
            """)
    int updateComputed(@Param("settlementId") String settlementId, @Param("amount") java.math.BigDecimal amount,
                       @Param("status") String status, @Param("differences") String differences);

    @Update("""
            UPDATE m4_period_settlement SET amount = #{amount}, status = #{status}
            WHERE settlement_id = #{settlementId}
            """)
    int updateReviewed(@Param("settlementId") String settlementId, @Param("amount") java.math.BigDecimal amount,
                       @Param("status") String status);

    /** 分页查询月薪账单；filterUser 非空时只返回该用户作为老人或劳务的账单。 */
    @Select("""
            <script>
            SELECT * FROM m4_period_settlement
            <where>
              <if test="status != null and status != ''">AND status = #{status}</if>
              <if test="contractId != null and contractId != ''">AND contract_id = #{contractId}</if>
              <if test="filterUser != null">AND (elder_id = #{filterUser} OR worker_id = #{filterUser})</if>
            </where>
            ORDER BY period_start DESC, settlement_id DESC
            </script>
            """)
    com.baomidou.mybatisplus.core.metadata.IPage<M4PeriodSettlementEntity> selectPayrollPage(
            com.baomidou.mybatisplus.extension.plugins.pagination.Page<M4PeriodSettlementEntity> page,
            @Param("status") String status, @Param("contractId") String contractId,
            @Param("filterUser") String filterUser);

    /** 统一结算查询提供方使用：一次性返回可见账单，由提供方调用方自行分页。 */
    @Select("""
            <script>
            SELECT * FROM m4_period_settlement
            <where>
              <if test="filterUser != null">AND (elder_id = #{filterUser} OR worker_id = #{filterUser})</if>
            </where>
            ORDER BY period_start DESC, settlement_id DESC
            </script>
            """)
    java.util.List<M4PeriodSettlementEntity> selectVisible(@Param("filterUser") String filterUser);

    @Select("SELECT * FROM m4_period_settlement WHERE contract_id = #{contractId} ORDER BY period_start ASC")
    java.util.List<M4PeriodSettlementEntity> selectByContract(@Param("contractId") String contractId);
}
