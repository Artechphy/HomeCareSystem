package com.homecare.mapper.agreement;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.agreement.M4RecurringPlanEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface PlanMapper extends BaseMapper<M4RecurringPlanEntity> {

    @Insert("""
            INSERT INTO m4_recurring_plan(plan_id, contract_id, version_no, frequency, month_day, start_time,
                end_time, effective_from, effective_to, status, monthly_salary)
            VALUES (#{planId}, #{contractId}, #{versionNo}, #{frequency}, #{monthDay}, #{startTime},
                #{endTime}, #{effectiveFrom}, #{effectiveTo}, #{status}, #{monthlySalary})
            """)
    int insertPlan(M4RecurringPlanEntity entity);

    @Select("SELECT * FROM m4_recurring_plan WHERE plan_id = #{planId}")
    M4RecurringPlanEntity selectByPlanId(@Param("planId") String planId);

    @Select("SELECT * FROM m4_recurring_plan WHERE plan_id = #{planId} FOR UPDATE")
    M4RecurringPlanEntity lockByPlanId(@Param("planId") String planId);

    @Select("SELECT * FROM m4_recurring_plan WHERE contract_id = #{contractId} ORDER BY version_no ASC, plan_id ASC")
    List<M4RecurringPlanEntity> selectByContract(@Param("contractId") String contractId);

    @Select("SELECT COALESCE(MAX(version_no), 0) FROM m4_recurring_plan WHERE contract_id = #{contractId}")
    int maxVersionNo(@Param("contractId") String contractId);

    @Update("UPDATE m4_recurring_plan SET status = #{status} WHERE plan_id = #{planId}")
    int updateStatus(@Param("planId") String planId, @Param("status") String status);

    @Update("UPDATE m4_recurring_plan SET effective_to = #{effectiveTo} WHERE plan_id = #{planId}")
    int updateEffectiveTo(@Param("planId") String planId, @Param("effectiveTo") LocalDate effectiveTo);
}
