package com.example.aixiaogou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.aixiaogou.entity.UserEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface UserMapper extends BaseMapper<UserEntity> {
    @Select("SELECT * FROM app_user WHERE id = #{userId} FOR UPDATE")
    UserEntity selectByIdForUpdate(@Param("userId") Long userId);
}
