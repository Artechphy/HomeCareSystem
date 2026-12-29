package com.homecare.mapper.dispatch;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.dispatch.AvailabilityEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface AvailabilityMapper extends BaseMapper<AvailabilityEntity> {

    @Select("""
            SELECT * FROM m2_availability
            WHERE worker_id = #{workerId}
              AND service_date = #{date}
            ORDER BY start_time
            """)
    List<AvailabilityEntity> selectByWorkerAndDate(@Param("workerId") String workerId,
                                                    @Param("date") LocalDate date);

    @Select("SELECT * FROM m2_availability WHERE availability_id = #{id} FOR UPDATE")
    AvailabilityEntity lockById(@Param("id") String availabilityId);

    /** gist 排他：同劳务同日区间重叠即冲突（左闭右开），返回冲突条数。 */
    @Select("""
            SELECT count(*) FROM m2_availability
            WHERE worker_id = #{workerId} AND service_date = #{date}
              AND tsrange(service_date + start_time, service_date + end_time, '[)')
                  && tsrange(#{date} + #{start}, #{date} + #{end}, '[)')
            """)
    int countOverlap(@Param("workerId") String workerId, @Param("date") LocalDate date,
                     @Param("start") java.time.LocalTime start, @Param("end") java.time.LocalTime end);
}
