package com.example.aixiaogou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.aixiaogou.entity.OrderEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface OrderMapper extends BaseMapper<OrderEntity> {

    @Update("UPDATE orders SET status = #{targetStatus} " +
            "WHERE id = #{orderId} AND user_id = #{userId} AND status = #{expectedStatus}")
    int transitionStatus(@Param("orderId") Long orderId,
                         @Param("userId") Long userId,
                         @Param("expectedStatus") String expectedStatus,
                         @Param("targetStatus") String targetStatus);

    @Select("SELECT * FROM orders WHERE id = #{orderId} FOR UPDATE")
    OrderEntity selectByIdForUpdate(@Param("orderId") Long orderId);
}
