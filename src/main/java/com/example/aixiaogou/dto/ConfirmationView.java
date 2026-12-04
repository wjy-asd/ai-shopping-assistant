package com.example.aixiaogou.dto;

import java.time.LocalDateTime;
import java.util.Map;

public record ConfirmationView(String challengeId, String nonce, String action,
                               String title, Map<String, Object> summary,
                               LocalDateTime expiresAt) {
}
