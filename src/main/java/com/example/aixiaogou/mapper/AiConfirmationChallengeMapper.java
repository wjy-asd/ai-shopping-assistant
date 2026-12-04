package com.example.aixiaogou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.aixiaogou.entity.AiConfirmationChallengeEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface AiConfirmationChallengeMapper extends BaseMapper<AiConfirmationChallengeEntity> {

    @Select("SELECT * FROM ai_confirmation_challenge WHERE challenge_id = #{challengeId} FOR UPDATE")
    AiConfirmationChallengeEntity selectByChallengeIdForUpdate(@Param("challengeId") String challengeId);

    @Select("SELECT * FROM ai_confirmation_challenge WHERE issued_request_id = #{requestId}")
    AiConfirmationChallengeEntity selectByIssuedRequestId(@Param("requestId") String requestId);

    @Select("SELECT COUNT(*) FROM ai_confirmation_challenge WHERE user_id = #{userId} " +
            "AND status = 'PENDING' AND expires_at > CURRENT_TIMESTAMP(6)")
    int countActivePending(@Param("userId") Long userId);

    @Update("UPDATE ai_confirmation_challenge SET status = 'EXPIRED', updated_at = CURRENT_TIMESTAMP(6) " +
            "WHERE status = 'PENDING' AND expires_at <= CURRENT_TIMESTAMP(6)")
    int expireDue();

    @Update("UPDATE ai_confirmation_challenge SET status = #{targetStatus}, " +
            "confirmation_request_id = #{confirmationRequestId}, result_reference = #{resultReference}, " +
            "result_json = #{resultJson}, consumed_at = #{consumedAt}, updated_at = #{updatedAt} " +
            "WHERE id = #{id} AND status = #{expectedStatus}")
    int transition(@Param("id") Long id,
                   @Param("expectedStatus") String expectedStatus,
                   @Param("targetStatus") String targetStatus,
                   @Param("confirmationRequestId") String confirmationRequestId,
                   @Param("resultReference") String resultReference,
                   @Param("resultJson") String resultJson,
                   @Param("consumedAt") java.time.LocalDateTime consumedAt,
                   @Param("updatedAt") java.time.LocalDateTime updatedAt);
}
