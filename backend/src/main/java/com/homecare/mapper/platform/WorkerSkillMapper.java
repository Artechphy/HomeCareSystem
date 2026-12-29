package com.homecare.mapper.platform;

import com.homecare.entity.platform.WorkerSkillEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WorkerSkillMapper {
    @Select("SELECT service_id FROM m1_worker_skill WHERE worker_id = #{workerId} ORDER BY service_id")
    List<String> selectServiceIds(@Param("workerId") String workerId);

    @Select("SELECT worker_id, service_id FROM m1_worker_skill")
    List<WorkerSkillEntity> selectAll();

    @Delete("DELETE FROM m1_worker_skill WHERE worker_id = #{workerId}")
    void deleteByWorker(@Param("workerId") String workerId);

    @Insert("""
            <script>
            INSERT INTO m1_worker_skill (worker_id, service_id) VALUES
            <foreach item="serviceId" collection="serviceIds" separator=",">
                (#{workerId}, #{serviceId})
            </foreach>
            </script>
            """)
    void insertAll(@Param("workerId") String workerId, @Param("serviceIds") List<String> serviceIds);
}
