package com.homecare.mapper.dispatch;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.dispatch.OnceSettlementEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OnceSettlementMapper extends BaseMapper<OnceSettlementEntity> {

    @Select("SELECT * FROM m2_once_settlement WHERE assignment_id = #{assignmentId}")
    OnceSettlementEntity selectByAssignment(@Param("assignmentId") String assignmentId);

    @Select("SELECT * FROM m2_once_settlement WHERE order_id = #{orderId}")
    OnceSettlementEntity selectByOrder(@Param("orderId") String orderId);

    /** 待复核按次明细：管理员复核台。 */
    @Select("""
            SELECT * FROM m2_once_settlement
            WHERE status = 'PENDING'
            ORDER BY created_at
            """)
    List<OnceSettlementEntity> selectPending();
}
