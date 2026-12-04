package com.example.aixiaogou.dto;

import java.util.Map;

public record ConfirmationExecutionResult(String action, boolean success, String message,
                                          Map<String, Object> data, boolean idempotentReplay) {
}
