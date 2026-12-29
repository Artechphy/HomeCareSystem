package com.homecare.mapper.platform;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.platform.ServiceItemEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ServiceItemMapper extends BaseMapper<ServiceItemEntity> {
    @Select("SELECT nextval('m1_service_id_seq')")
    long nextServiceNumber();
}
