package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;

import com.example.aixiaogou.dto.CartSnapshot;
import com.example.aixiaogou.entity.CartEntity;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.entity.UserEntity;
import com.example.aixiaogou.mapper.CartMapper;
import com.example.aixiaogou.mapper.ProductMapper;
import com.example.aixiaogou.mapper.UserMapper;
import org.junit.jupiter.api.Test;

class CartSnapshotServiceTest {
    @Test
    void snapshotUsesStableOrderBigDecimalAndLocksAllRows() {
        UserMapper users = mock(UserMapper.class);
        CartMapper carts = mock(CartMapper.class);
        ProductMapper products = mock(ProductMapper.class);
        when(users.selectByIdForUpdate(1L)).thenReturn(new UserEntity());
        CartEntity second = cart(20L, 2L, 1);
        CartEntity first = cart(10L, 1L, 2);
        when(carts.selectByUserForUpdate(1L)).thenReturn(List.of(second, first));
        when(products.selectByIdForUpdate(1L)).thenReturn(product(1L, "甲", "1.20", 10));
        when(products.selectByIdForUpdate(2L)).thenReturn(product(2L, "乙", "2.30", 5));

        CartSnapshot snapshot = new CartSnapshotService(users, carts, products).captureLocked(1L);

        assertEquals(List.of(1L, 2L), snapshot.items().stream().map(i -> i.productId()).toList());
        assertEquals(new BigDecimal("4.70"), snapshot.totalAmount());
        assertEquals(3, snapshot.totalQuantity());
        assertEquals(64, snapshot.fingerprint().length());
        verify(products).selectByIdForUpdate(1L);
        verify(products).selectByIdForUpdate(2L);
    }

    private CartEntity cart(Long id, Long productId, int quantity) {
        CartEntity value = new CartEntity(); value.setId(id); value.setUserId(1L);
        value.setProductId(productId); value.setQuantity(quantity); return value;
    }

    private ProductEntity product(Long id, String name, String price, int stock) {
        ProductEntity value = new ProductEntity(); value.setId(id); value.setName(name);
        value.setPrice(new BigDecimal(price)); value.setStock(stock); return value;
    }
}
