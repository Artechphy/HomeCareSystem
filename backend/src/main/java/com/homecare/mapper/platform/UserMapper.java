package com.homecare.mapper.platform;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.platform.UserEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface UserMapper extends BaseMapper<UserEntity> {
    @Select("SELECT user_id, role, name, phone, status FROM m1_user WHERE user_id = #{userId} FOR UPDATE")
    UserEntity lockById(@Param("userId") String userId);

    @Select("""
            SELECT u.user_id, u.role, u.name, u.phone, u.status
            FROM m1_worker_skill s
            JOIN m1_user u ON u.user_id = s.worker_id
            WHERE s.service_id = #{serviceId} AND u.role = 'WORKER' AND u.status = 'ACTIVE'
            ORDER BY u.user_id
            """)
    List<UserEntity> selectActiveWorkers(@Param("serviceId") String serviceId);
}
