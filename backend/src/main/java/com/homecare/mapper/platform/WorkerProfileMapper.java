package com.homecare.mapper.platform;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.platform.WorkerProfileEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface WorkerProfileMapper extends BaseMapper<WorkerProfileEntity> {
    @Insert("""
            INSERT INTO m1_worker_profile (user_id, available_summary)
            VALUES (#{userId}, #{availableSummary})
            ON CONFLICT (user_id) DO UPDATE SET available_summary = EXCLUDED.available_summary
            """)
    void upsertSummary(@Param("userId") String userId, @Param("availableSummary") String availableSummary);

    @Insert("INSERT INTO m1_worker_profile (user_id) VALUES (#{userId}) ON CONFLICT (user_id) DO NOTHING")
    void ensureExists(@Param("userId") String userId);
}
