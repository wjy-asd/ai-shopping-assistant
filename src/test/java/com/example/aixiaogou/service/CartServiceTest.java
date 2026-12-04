package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.entity.CartEntity;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.mapper.CartMapper;
import com.example.aixiaogou.mapper.UserMapper;
import com.example.aixiaogou.entity.UserEntity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock CartMapper cartMapper;
    @Mock ProductService productService;
    @Mock UserMapper userMapper;
    @InjectMocks CartService cartService;

    @Test
    void addRejectsQuantityOverStock() {
        when(userMapper.selectByIdForUpdate(1L)).thenReturn(new UserEntity());
        ProductEntity product = product(5, 2);
        when(productService.getAuthoritativeById(5L)).thenReturn(product);
        when(cartMapper.selectOne(any())).thenReturn(null);

        assertThrows(DomainException.class, () -> cartService.add(1L, 5L, 3));
        verify(cartMapper, never()).insert(any(CartEntity.class));
    }

    @Test
    void addRejectsExistingQuantityOverStock() {
        when(userMapper.selectByIdForUpdate(1L)).thenReturn(new UserEntity());
        ProductEntity product = product(5, 3);
        CartEntity existing = cart(1L, 5L, 2L, 2);
        when(productService.getAuthoritativeById(5L)).thenReturn(product);
        when(cartMapper.selectOne(any())).thenReturn(existing);

        assertThrows(DomainException.class, () -> cartService.add(1L, 5L, 2));
        verify(cartMapper, never()).updateById(any(CartEntity.class));
    }

    @Test
    void updateRejectsQuantityOverStock() {
        when(userMapper.selectByIdForUpdate(1L)).thenReturn(new UserEntity());
        ProductEntity product = product(5, 2);
        CartEntity cart = cart(10L, 1L, 5L, 1);
        when(cartMapper.selectById(10L)).thenReturn(cart);
        when(productService.getAuthoritativeById(5L)).thenReturn(product);

        assertThrows(DomainException.class, () -> cartService.updateQuantity(1L, 10L, 3));
        verify(cartMapper, never()).updateById(any(CartEntity.class));
    }

    private ProductEntity product(long id, int stock) {
        ProductEntity value = new ProductEntity();
        value.setId(id);
        value.setName("测试商品");
        value.setStock(stock);
        return value;
    }

    private CartEntity cart(long id, long userId, long productId, int quantity) {
        CartEntity value = new CartEntity();
        value.setId(id);
        value.setUserId(userId);
        value.setProductId(productId);
        value.setQuantity(quantity);
        return value;
    }
}
