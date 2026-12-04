package com.example.aixiaogou.auth;

public record AuthResponse(String token, Long userId, String username, String nickname) {
}
