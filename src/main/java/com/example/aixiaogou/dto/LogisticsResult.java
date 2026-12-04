package com.example.aixiaogou.dto;

import java.time.LocalDateTime;

public record LogisticsResult(String orderNo, String status, String location,
                              LocalDateTime updatedAt) {
}
