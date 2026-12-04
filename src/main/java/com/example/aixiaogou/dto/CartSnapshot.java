package com.example.aixiaogou.dto;

import java.math.BigDecimal;
import java.util.List;

public record CartSnapshot(String schemaVersion, Long userId, List<CartSnapshotItem> items,
                           Integer totalQuantity, BigDecimal totalAmount, String fingerprint) {
    public CartSnapshot {
        items = List.copyOf(items);
    }
}
