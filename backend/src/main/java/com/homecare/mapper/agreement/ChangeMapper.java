package com.homecare.mapper.agreement;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homecare.entity.agreement.M4ChangeEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface ChangeMapper extends BaseMapper<M4ChangeEntity> {

    @Insert("""
            INSERT INTO m4_change(change_id, contract_id, plan_id, kind, effective_date, proposer_id, reason,
                status, created_at)
            VALUES (#{changeId}, #{contractId}, #{planId}, #{kind}, #{effectiveDate}, #{proposerId}, #{reason},
                #{status}, #{createdAt})
            """)
    int insertChange(M4ChangeEntity entity);

    @Select("SELECT * FROM m4_change WHERE change_id = #{changeId}")
    M4ChangeEntity selectByChangeId(@Param("changeId") String changeId);

    @Select("SELECT * FROM m4_change WHERE change_id = #{changeId} FOR UPDATE")
    M4ChangeEntity lockByChangeId(@Param("changeId") String changeId);

    @Select("SELECT * FROM m4_change WHERE contract_id = #{contractId} ORDER BY created_at ASC, change_id ASC")
    List<M4ChangeEntity> selectByContract(@Param("contractId") String contractId);

    @Select("""
            SELECT * FROM m4_change
            WHERE contract_id = #{contractId} AND status = 'PENDING'
            ORDER BY created_at DESC, change_id DESC LIMIT 1
            """)
    M4ChangeEntity selectPendingByContract(@Param("contractId") String contractId);

    @Update("UPDATE m4_change SET status = #{status} WHERE change_id = #{changeId}")
    int updateStatus(@Param("changeId") String changeId, @Param("status") String status);

    @Select("""
            <script>
            SELECT * FROM m4_change
            WHERE contract_id = #{contractId} AND status = 'ACCEPTED' AND kind = #{kind}
            <if test="effectiveAfter != null">AND effective_date &gt; #{effectiveAfter}</if>
            ORDER BY effective_date ASC, created_at ASC, change_id ASC
            </script>
            """)
    List<M4ChangeEntity> selectAcceptedByKind(@Param("contractId") String contractId,
                                              @Param("kind") String kind,
                                              @Param("effectiveAfter") LocalDate effectiveAfter);

    /** 已批准的生命周期变动（暂停/恢复/解除），按生效日升序；是否已落地看是否存在 SYSTEM 确认行。 */
    @Select("""
            SELECT * FROM m4_change
            WHERE contract_id = #{contractId} AND status = 'ACCEPTED'
              AND kind IN ('PAUSE', 'RESUME', 'TERMINATE')
            ORDER BY effective_date ASC, created_at ASC, change_id ASC
            """)
    List<M4ChangeEntity> selectAcceptedLifecycle(@Param("contractId") String contractId);

    /** 跨合同：已批准且生效日已到、但尚未落地（无 SYSTEM 行）的生命周期变动所属合同。 */
    @Select("""
            SELECT DISTINCT c.contract_id FROM m4_change c
            WHERE c.status = 'ACCEPTED' AND c.kind IN ('PAUSE', 'RESUME', 'TERMINATE')
              AND c.effective_date <= #{today}
              AND NOT EXISTS (SELECT 1 FROM m4_confirmation x
                              WHERE x.change_id = c.change_id AND x.actor_id = 'SYSTEM')
            ORDER BY c.contract_id
            """)
    List<String> selectDueLifecycleContractIds(@Param("today") LocalDate today);

    @Select("""
            SELECT * FROM m4_change
            WHERE contract_id = #{contractId} AND status = 'ACCEPTED'
              AND kind IN ('PAUSE', 'RESUME', 'TERMINATE', 'AMEND', 'LEAVE')
              AND effective_date >= #{fromInclusive} AND effective_date < #{toExclusive}
            ORDER BY effective_date ASC, created_at ASC
            """)
    List<M4ChangeEntity> selectAcceptedBetween(@Param("contractId") String contractId,
                                               @Param("fromInclusive") LocalDate fromInclusive,
                                               @Param("toExclusive") LocalDate toExclusive);

    /**
     * 来源授权：条款版本已生效，或该版本正处于一次已获双方同意的待生效请求（签约/改约/恢复）之下。
     * 仅当合同双方均对该请求投出同意票时返回大于 0。
     */
    @Select("""
            SELECT count(*) FROM m4_change c
            JOIN m4_confirmation a ON a.change_id = c.change_id AND a.actor_id = #{elderId} AND a.approved = TRUE
            JOIN m4_confirmation b ON b.change_id = c.change_id AND b.actor_id = #{workerId} AND b.approved = TRUE
            WHERE c.contract_id = #{contractId} AND c.plan_id = #{planId}
              AND c.status IN ('PENDING', 'ACCEPTED') AND c.kind IN ('SIGN', 'AMEND', 'RESUME')
            """)
    int countDoubleApproved(@Param("contractId") String contractId, @Param("planId") String planId,
                            @Param("elderId") String elderId, @Param("workerId") String workerId);
}
