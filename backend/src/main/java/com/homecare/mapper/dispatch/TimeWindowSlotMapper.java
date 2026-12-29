package com.homecare.mapper.dispatch;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.dispatch.TimeWindowSlotEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface TimeWindowSlotMapper extends BaseMapper<TimeWindowSlotEntity> {

    /** 个人或监管日历：owner 在给定日的 LOCKED 占用。 */
    @Select("""
            SELECT * FROM m2_time_window_slot
            WHERE status = 'LOCKED'
              AND (#{ownerId} IS NULL OR owner_id = #{ownerId})
              AND (#{date} IS NULL OR service_date = #{date})
            ORDER BY service_date, start_time, owner_id
            """)
    List<TimeWindowSlotEntity> selectCalendar(@Param("ownerId") String ownerId, @Param("date") LocalDate date);

    /** gist 排他预检：该 owner 在窗口内是否已有 LOCKED 占用。 */
    @Select("""
            SELECT count(*) FROM m2_time_window_slot
            WHERE status = 'LOCKED' AND owner_id = #{ownerId} AND service_date = #{date}
              AND tsrange(service_date + start_time, service_date + end_time, '[)')
                  && tsrange(#{date} + #{start}, #{date} + #{end}, '[)')
            """)
    int countOverlap(@Param("ownerId") String ownerId, @Param("date") LocalDate date,
                     @Param("start") java.time.LocalTime start, @Param("end") java.time.LocalTime end);

    /** 释放一个发生项的双人占用；释放后 UNIQUE 允许同 key 重新插入但业务层禁止复活。 */
    @Update("""
            UPDATE m2_time_window_slot SET status = 'RELEASED'
            WHERE source_type = #{sourceType} AND visit_id = #{visitId} AND status = 'LOCKED'
            """)
    int releaseByVisit(@Param("sourceType") String sourceType, @Param("visitId") String visitId);

    @Select("""
            SELECT * FROM m2_time_window_slot
            WHERE source_type = #{sourceType} AND visit_id = #{visitId}
            """)
    List<TimeWindowSlotEntity> selectByVisit(@Param("sourceType") String sourceType,
                                              @Param("visitId") String visitId);

    /** 已整体释放、不可复活的 idempotencyKey（source_type:visit_id）。 */
    @Select("""
            SELECT DISTINCT a.source_type || ':' || a.visit_id
            FROM m2_time_window_slot a
            WHERE a.status = 'RELEASED'
              AND NOT EXISTS (
                SELECT 1 FROM m2_time_window_slot b
                WHERE b.source_type = a.source_type AND b.visit_id = a.visit_id AND b.status = 'LOCKED'
              )
            """)
    List<String> selectReleasedKeys();

    /** 全部 LOCKED 占用，供领域判定重建。 */
    @Select("SELECT * FROM m2_time_window_slot WHERE status = 'LOCKED' ORDER BY service_date, start_time, owner_id")
    List<TimeWindowSlotEntity> selectAllLocked();
}
