package com.homecare.mapper.agreement;

import com.homecare.entity.agreement.M4ConfirmationEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ConfirmationMapper {

    @Insert("""
            INSERT INTO m4_confirmation(change_id, actor_id, approved, created_at)
            VALUES (#{changeId}, #{actorId}, #{approved}, #{createdAt})
            """)
    int insertConfirmation(M4ConfirmationEntity entity);

    @Insert("""
            INSERT INTO m4_confirmation(change_id, actor_id, approved, created_at)
            VALUES (#{changeId}, #{actorId}, #{approved}, #{createdAt})
            ON CONFLICT (change_id, actor_id) DO NOTHING
            """)
    int insertConfirmationIdempotent(M4ConfirmationEntity entity);

    /** 参与方表决记录；SYSTEM 行是落地标记，不属于任何一方投票，对外视图过滤。 */
    @Select("SELECT * FROM m4_confirmation WHERE change_id = #{changeId} AND actor_id <> 'SYSTEM' "
            + "ORDER BY created_at ASC, actor_id ASC")
    List<M4ConfirmationEntity> selectByChange(@Param("changeId") String changeId);

    @Select("SELECT * FROM m4_confirmation WHERE change_id = #{changeId} AND actor_id = #{actorId}")
    M4ConfirmationEntity selectOne(@Param("changeId") String changeId, @Param("actorId") String actorId);

    @Select("SELECT count(*) FROM m4_confirmation WHERE change_id = #{changeId} AND approved = TRUE "
            + "AND actor_id <> 'SYSTEM'")
    int countApproved(@Param("changeId") String changeId);
}
