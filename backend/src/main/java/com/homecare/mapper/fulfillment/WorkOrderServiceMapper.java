package com.homecare.mapper.fulfillment;

import com.homecare.entity.fulfillment.M3WorkOrderServiceEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WorkOrderServiceMapper {
    @Insert("""
            INSERT INTO m3_work_order_service (order_id, service_id, minutes, service_name)
            VALUES (#{orderId}, #{serviceId}, #{minutes}, #{serviceName})
            """)
    int insert(M3WorkOrderServiceEntity entity);

    @Select("""
            SELECT order_id, service_id, minutes, service_name FROM m3_work_order_service
            WHERE order_id = #{orderId} ORDER BY service_id ASC
            """)
    List<M3WorkOrderServiceEntity> listByOrderId(@Param("orderId") String orderId);

    @Select("""
            <script>
            SELECT order_id, service_id, minutes, service_name FROM m3_work_order_service
            WHERE order_id IN
            <foreach collection="orderIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY order_id ASC, service_id ASC
            </script>
            """)
    List<M3WorkOrderServiceEntity> listByOrderIds(@Param("orderIds") List<String> orderIds);
}