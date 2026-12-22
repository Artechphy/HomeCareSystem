package com.homecare.mapper.platform;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.platform.ElderProfileEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ElderProfileMapper extends BaseMapper<ElderProfileEntity> {
    @Insert("""
            INSERT INTO m1_elder_profile (user_id, age, address, emergency_note)
            VALUES (#{userId}, #{age}, #{address}, #{emergencyNote})
            ON CONFLICT (user_id) DO UPDATE
            SET age = EXCLUDED.age, address = EXCLUDED.address, emergency_note = EXCLUDED.emergency_note
            """)
    void upsert(ElderProfileEntity profile);
}
