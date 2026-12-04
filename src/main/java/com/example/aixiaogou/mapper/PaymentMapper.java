package com.example.aixiaogou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.aixiaogou.entity.PaymentEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

public interface PaymentMapper extends BaseMapper<PaymentEntity> {

    @Update("UPDATE payment_order SET status = #{targetStatus}, paid_at = #{paidAt} " +
            "WHERE id = #{paymentId} AND user_id = #{userId} AND status = #{expectedStatus}")
    int transitionStatus(@Param("paymentId") Long paymentId,
                         @Param("userId") Long userId,
                         @Param("expectedStatus") String expectedStatus,
                         @Param("targetStatus") String targetStatus,
                         @Param("paidAt") LocalDateTime paidAt);

    @Update("UPDATE payment_order SET status = #{targetStatus} " +
            "WHERE order_no = #{orderNo} AND user_id = #{userId} " +
            "AND status IN (#{pendingStatus}, #{failedStatus})")
    int cancelUnpaidByOrderNo(@Param("orderNo") String orderNo,
                              @Param("userId") Long userId,
                              @Param("pendingStatus") String pendingStatus,
                              @Param("failedStatus") String failedStatus,
                              @Param("targetStatus") String targetStatus);

    @Select("SELECT * FROM payment_order WHERE id = #{paymentId} FOR UPDATE")
    PaymentEntity selectByIdForUpdate(@Param("paymentId") Long paymentId);
}
