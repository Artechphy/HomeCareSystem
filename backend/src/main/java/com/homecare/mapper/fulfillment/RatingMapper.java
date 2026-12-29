package com.homecare.mapper.fulfillment;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.fulfillment.M3RatingEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RatingMapper extends BaseMapper<M3RatingEntity> {
    @Select("SELECT order_id, rating, comment, created_at FROM m3_rating WHERE order_id = #{orderId}")
    M3RatingEntity selectByOrderId(@Param("orderId") String orderId);

    @Select("""
            SELECT avg(r.rating)::float8 FROM m3_rating r
            JOIN m3_work_order o ON o.order_id = r.order_id
            WHERE o.worker_id = #{workerId} AND o.status = 'COMPLETED'
            """)
    Double averageWorkerRating(@Param("workerId") String workerId);

    @Select("""
            SELECT count(*) FROM m3_rating r
            JOIN m3_work_order o ON o.order_id = r.order_id
            WHERE o.worker_id = #{workerId} AND o.status = 'COMPLETED'
            """)
    int countWorkerRatings(@Param("workerId") String workerId);

    @Select("""
            SELECT count(*) FROM m3_work_order
            WHERE worker_id = #{workerId} AND elder_id = #{elderId} AND status = 'COMPLETED'
            """)
    int countCompletedTogether(@Param("workerId") String workerId, @Param("elderId") String elderId);
}