package com.example.aixiaogou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.aixiaogou.entity.CartEntity;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface CartMapper extends BaseMapper<CartEntity> {
    @Select("SELECT * FROM cart WHERE user_id = #{userId} ORDER BY product_id, id FOR UPDATE")
    List<CartEntity> selectByUserForUpdate(@Param("userId") Long userId);
}
