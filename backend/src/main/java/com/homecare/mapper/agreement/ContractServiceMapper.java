package com.homecare.mapper.agreement;

import com.homecare.entity.agreement.M4ContractServiceEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ContractServiceMapper {

    @Select("SELECT * FROM m4_contract_service WHERE plan_id = #{planId} ORDER BY service_id ASC")
    List<M4ContractServiceEntity> selectByPlan(@Param("planId") String planId);

    @Insert("INSERT INTO m4_contract_service(plan_id, service_id, minutes) VALUES (#{planId}, #{serviceId}, #{minutes})")
    int insertRow(M4ContractServiceEntity entity);
}
