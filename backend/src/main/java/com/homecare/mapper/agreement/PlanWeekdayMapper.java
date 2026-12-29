package com.homecare.mapper.agreement;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PlanWeekdayMapper {

    @Select("SELECT weekday FROM m4_recurring_plan_weekday WHERE plan_id = #{planId} ORDER BY weekday ASC")
    List<Integer> selectWeekdays(@Param("planId") String planId);

    @Insert("INSERT INTO m4_recurring_plan_weekday(plan_id, weekday) VALUES (#{planId}, #{weekday})")
    int insertWeekday(@Param("planId") String planId, @Param("weekday") int weekday);
}
