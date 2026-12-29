package com.homecare.mapper.agreement;

import com.homecare.entity.agreement.M4AdjustmentEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface AdjustmentMapper {

    @Insert("""
            INSERT INTO m4_adjustment(adjustment_id, settlement_id, reviewer_id, reason, created_at,
                old_amount, new_amount)
            VALUES (#{adjustmentId}, #{settlementId}, #{reviewerId}, #{reason}, #{createdAt},
                #{oldAmount}, #{newAmount})
            """)
    int insertAdjustment(M4AdjustmentEntity entity);

    @Select("SELECT * FROM m4_adjustment WHERE settlement_id = #{settlementId} ORDER BY created_at ASC, adjustment_id ASC")
    List<M4AdjustmentEntity> selectBySettlement(@Param("settlementId") String settlementId);
}
