package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.auth.LoginRequest;
import com.example.aixiaogou.auth.RegisterRequest;
import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.entity.UserEntity;
import com.example.aixiaogou.mapper.UserMapper;
import com.example.aixiaogou.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {
    @Mock UserMapper userMapper;
    @Mock JwtService jwtService;
    @Mock PasswordEncoder passwordEncoder;
    @InjectMocks UserService userService;

    @Test
    void registerStoresOnlyPasswordHash() {
        when(userMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(passwordEncoder.encode("Demo@12345")).thenReturn("bcrypt-hash");
        UserEntity result = userService.register(new RegisterRequest("alice", "Demo@12345", "Alice"));
        assertEquals("alice", result.getUsername());
        assertNotEquals("Demo@12345", result.getPasswordHash());
        assertEquals("bcrypt-hash", result.getPasswordHash());
        verify(userMapper).insert(result);
    }

    @Test
    void duplicateUsernameIsRejected() {
        when(userMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(user(1L, "alice", "hash"));
        assertThrows(DomainException.class, () -> userService.register(new RegisterRequest("alice", "Demo@12345", null)));
        verify(userMapper, never()).insert(any(UserEntity.class));
    }

    @Test
    void loginRequiresCorrectPassword() {
        when(userMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(user(1L, "alice", "hash"));
        when(passwordEncoder.matches("Demo@12345", "hash")).thenReturn(true);
        when(passwordEncoder.matches("wrongpass", "hash")).thenReturn(false);
        when(jwtService.createToken(1L, "alice")).thenReturn("token");
        assertEquals("token", userService.login(new LoginRequest("alice", "Demo@12345")).token());
        assertThrows(DomainException.class, () -> userService.login(new LoginRequest("alice", "wrongpass")));
    }

    @Test
    void weakPasswordIsRejected() {
        assertThrows(DomainException.class, () -> userService.register(new RegisterRequest("alice", "short", null)));
        verifyNoInteractions(userMapper);
    }

    private UserEntity user(Long id, String username, String hash) {
        UserEntity user = new UserEntity();
        user.setId(id); user.setUsername(username); user.setDisplayName(username); user.setPasswordHash(hash);
        return user;
    }
}
