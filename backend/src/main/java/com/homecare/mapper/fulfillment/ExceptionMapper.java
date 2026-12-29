package com.homecare.mapper.fulfillment;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.fulfillment.M3ExceptionEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface ExceptionMapper extends BaseMapper<M3ExceptionEntity> {
    @Select("SELECT * FROM m3_exception WHERE order_id = #{orderId} AND decision IS NULL")
    M3ExceptionEntity selectOpenByOrderId(@Param("orderId") String orderId);

    @Select("""
            SELECT * FROM m3_exception WHERE order_id = #{orderId}
            ORDER BY created_at ASC, case_id ASC
            """)
    List<M3ExceptionEntity> listByOrderId(@Param("orderId") String orderId);

    @Select("SELECT * FROM m3_exception WHERE case_id = #{caseId}")
    M3ExceptionEntity selectByCaseId(@Param("caseId") String caseId);

    @Select("SELECT * FROM m3_exception WHERE case_id = #{caseId} FOR UPDATE")
    M3ExceptionEntity lockByCaseId(@Param("caseId") String caseId);

    @Update("""
            UPDATE m3_exception
            SET decision = #{decision}, reviewer_id = #{reviewerId}, review_note = #{note}, reviewed_at = #{at}
            WHERE case_id = #{caseId} AND decision IS NULL
            """)
    int decide(@Param("caseId") String caseId, @Param("decision") String decision,
               @Param("reviewerId") String reviewerId, @Param("note") String note,
               @Param("at") OffsetDateTime at);

    @Select("""
            <script>
            SELECT e.* FROM m3_exception e
            <where>
              <if test="orderId != null">AND e.order_id = #{orderId}</if>
              <if test="restricted">AND EXISTS (SELECT 1 FROM m3_work_order o
                  WHERE o.order_id = e.order_id AND (o.elder_id = #{userId} OR o.worker_id = #{userId}))</if>
            </where>
            ORDER BY e.created_at DESC, e.case_id ASC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<M3ExceptionEntity> selectPageFiltered(@Param("orderId") String orderId, @Param("restricted") boolean restricted,
                                               @Param("userId") String userId, @Param("limit") int limit,
                                               @Param("offset") int offset);

    @Select("""
            <script>
            SELECT count(*) FROM m3_exception e
            <where>
              <if test="orderId != null">AND e.order_id = #{orderId}</if>
              <if test="restricted">AND EXISTS (SELECT 1 FROM m3_work_order o
                  WHERE o.order_id = e.order_id AND (o.elder_id = #{userId} OR o.worker_id = #{userId}))</if>
            </where>
            </script>
            """)
    long countFiltered(@Param("orderId") String orderId, @Param("restricted") boolean restricted,
                       @Param("userId") String userId);
}