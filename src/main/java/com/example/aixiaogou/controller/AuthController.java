package com.example.aixiaogou.controller;

import com.example.aixiaogou.auth.AuthResponse;
import com.example.aixiaogou.auth.LoginRequest;
import com.example.aixiaogou.auth.RegisterRequest;
import com.example.aixiaogou.common.Result;
import com.example.aixiaogou.entity.UserEntity;
import com.example.aixiaogou.service.UserService;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/register")
    public Result<Long> register(@RequestBody RegisterRequest request) {
        UserEntity user = userService.register(request);
        return Result.ok(user.getId());
    }

    @PostMapping("/login")
    public Result<AuthResponse> login(@RequestBody LoginRequest request) {
        return Result.ok(userService.login(request));
    }
}
