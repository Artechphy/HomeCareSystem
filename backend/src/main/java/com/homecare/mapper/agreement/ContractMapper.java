package com.homecare.mapper.agreement;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.agreement.M4ServiceContractEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ContractMapper extends BaseMapper<M4ServiceContractEntity> {

    @Insert("""
            INSERT INTO m4_service_contract(contract_id, elder_id, worker_id, initiator_id, request_id, status,
                start_date, end_date, renewed_from, created_at)
            VALUES (#{contractId}, #{elderId}, #{workerId}, #{initiatorId}, #{requestId}, #{status},
                #{startDate}, #{endDate}, #{renewedFrom}, #{createdAt})
            """)
    int insertContract(M4ServiceContractEntity entity);

    @Select("SELECT * FROM m4_service_contract WHERE contract_id = #{contractId}")
    M4ServiceContractEntity selectByContractId(@Param("contractId") String contractId);

    @Select("SELECT * FROM m4_service_contract WHERE contract_id = #{contractId} FOR UPDATE")
    M4ServiceContractEntity lockByContractId(@Param("contractId") String contractId);

    @Select("SELECT * FROM m4_service_contract WHERE initiator_id = #{initiatorId} AND request_id = #{requestId}")
    M4ServiceContractEntity selectByRequest(@Param("initiatorId") String initiatorId,
                                            @Param("requestId") String requestId);

    @Update("UPDATE m4_service_contract SET status = #{status} WHERE contract_id = #{contractId}")
    int updateStatus(@Param("contractId") String contractId, @Param("status") String status);

    /** 每日上海零点到期任务：只把 ACTIVE/PAUSED 且已过止日的合同标为 EXPIRED，不覆盖提前解除。 */
    @Update("""
            UPDATE m4_service_contract SET status = 'EXPIRED'
            WHERE status IN ('ACTIVE', 'PAUSED') AND end_date < #{today}
            """)
    int expireDue(@Param("today") java.time.LocalDate today);
}
