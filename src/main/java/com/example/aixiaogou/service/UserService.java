package com.example.aixiaogou.service;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.auth.AuthResponse;
import com.example.aixiaogou.auth.LoginRequest;
import com.example.aixiaogou.auth.RegisterRequest;
import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.entity.UserEntity;
import com.example.aixiaogou.mapper.UserMapper;
import com.example.aixiaogou.security.JwtService;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public UserService(UserMapper userMapper, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public UserEntity register(RegisterRequest request) {
        validateCredentials(request == null ? null : request.username(), request == null ? null : request.password());
        if (userMapper.selectOne(new LambdaQueryWrapper<UserEntity>()
                .eq(UserEntity::getUsername, request.username())) != null) {
            throw new DomainException(409, "用户名已存在");
        }
        UserEntity user = new UserEntity();
        user.setUsername(request.username().trim());
        user.setDisplayName(request.nickname() == null || request.nickname().isBlank()
                ? request.username().trim() : request.nickname().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setCreatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user;
    }

    public AuthResponse login(LoginRequest request) {
        if (request == null || request.username() == null || request.password() == null) {
            throw new DomainException(400, "用户名和密码不能为空");
        }
        UserEntity user = userMapper.selectOne(new LambdaQueryWrapper<UserEntity>()
                .eq(UserEntity::getUsername, request.username().trim()));
        if (user == null || user.getPasswordHash() == null
                || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new DomainException(401, "用户名或密码错误");
        }
        String token = jwtService.createToken(user.getId(), user.getUsername());
        return new AuthResponse(token, user.getId(), user.getUsername(), user.getDisplayName());
    }

    private void validateCredentials(String username, String password) {
        if (username == null || username.trim().length() < 3 || username.trim().length() > 50) {
            throw new DomainException(400, "用户名长度必须为 3-50 个字符");
        }
        if (password == null || password.length() < 8 || password.length() > 72) {
            throw new DomainException(400, "密码长度必须为 8-72 个字符");
        }
    }
}
