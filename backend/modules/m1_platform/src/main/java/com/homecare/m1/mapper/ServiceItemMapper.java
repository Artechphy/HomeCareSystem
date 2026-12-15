package com.homecare.m1.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.m1.entity.ServiceItemEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ServiceItemMapper extends BaseMapper<ServiceItemEntity> {
    @Select("SELECT nextval('m1_service_id_seq')")
    long nextServiceNumber();
}
