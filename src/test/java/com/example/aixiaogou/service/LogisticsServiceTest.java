package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.entity.LogisticsEntity;
import com.example.aixiaogou.mapper.LogisticsMapper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LogisticsServiceTest {

    @Mock LogisticsMapper logisticsMapper;
    @InjectMocks LogisticsService logisticsService;

    @Test
    void cannotReadAnotherUsersLogistics() {
        LogisticsEntity logistics = new LogisticsEntity();
        logistics.setOrderNo("ORD-2");
        logistics.setUserId(2L);
        when(logisticsMapper.selectOne(any())).thenReturn(logistics);

        assertThrows(DomainException.class, () -> logisticsService.getByOrderNo(1L, "ORD-2"));
    }
}
