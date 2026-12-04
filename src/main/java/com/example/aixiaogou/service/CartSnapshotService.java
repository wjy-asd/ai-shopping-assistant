package com.example.aixiaogou.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.CartSnapshot;
import com.example.aixiaogou.dto.CartSnapshotItem;
import com.example.aixiaogou.entity.CartEntity;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.mapper.CartMapper;
import com.example.aixiaogou.mapper.ProductMapper;
import com.example.aixiaogou.mapper.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CartSnapshotService {
    public static final String SCHEMA_VERSION = "cart-snapshot-v1";

    private final UserMapper userMapper;
    private final CartMapper cartMapper;
    private final ProductMapper productMapper;

    public CartSnapshotService(UserMapper userMapper, CartMapper cartMapper, ProductMapper productMapper) {
        this.userMapper = userMapper;
        this.cartMapper = cartMapper;
        this.productMapper = productMapper;
    }

    /** 调用方必须已开启事务；锁顺序固定为 user -> cart -> product。 */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = DomainException.class)
    public CartSnapshot captureLocked(Long userId) {
        if (userId == null || userId <= 0) throw new DomainException(400, "用户 ID 无效");
        if (userMapper.selectByIdForUpdate(userId) == null) throw new DomainException(401, "认证用户不存在");

        List<CartEntity> carts = new ArrayList<>(cartMapper.selectByUserForUpdate(userId));
        carts.sort(Comparator.comparing(CartEntity::getProductId).thenComparing(CartEntity::getId));
        List<CartSnapshotItem> items = new ArrayList<>();
        int totalQuantity = 0;
        BigDecimal totalAmount = money(BigDecimal.ZERO);
        for (CartEntity cart : carts) {
            ProductEntity product = productMapper.selectByIdForUpdate(cart.getProductId());
            if (product == null) throw new DomainException(404, "商品不存在：" + cart.getProductId());
            if (Boolean.FALSE.equals(product.getActive())) {
                throw new DomainException(409, "商品已下架，请从购物车移除后重试：" + product.getName());
            }
            if (cart.getQuantity() == null || cart.getQuantity() <= 0) {
                throw new DomainException(409, "购物车数量异常，请重新选择商品");
            }
            BigDecimal price = money(product.getPrice());
            BigDecimal subtotal = money(price.multiply(BigDecimal.valueOf(cart.getQuantity())));
            items.add(new CartSnapshotItem(cart.getId(), product.getId(), product.getName(),
                    cart.getQuantity(), price, subtotal, product.getStock()));
            totalQuantity += cart.getQuantity();
            totalAmount = money(totalAmount.add(subtotal));
        }
        String canonical = canonical(items, totalQuantity, totalAmount);
        return new CartSnapshot(SCHEMA_VERSION, userId, items, totalQuantity, totalAmount, sha256(canonical));
    }

    public static BigDecimal money(BigDecimal value) {
        if (value == null) throw new DomainException(409, "商品金额缺失");
        try {
            return value.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new DomainException(409, "商品金额精度异常");
        }
    }

    private String canonical(List<CartSnapshotItem> items, int totalQuantity, BigDecimal totalAmount) {
        StringBuilder value = new StringBuilder(SCHEMA_VERSION).append('|');
        for (CartSnapshotItem item : items) {
            value.append(item.cartId()).append(':').append(item.productId()).append(':')
                    .append(lengthPrefixed(item.productName())).append(':').append(item.quantity()).append(':')
                    .append(item.unitPrice().toPlainString()).append(':')
                    .append(item.subtotal().toPlainString()).append(';');
        }
        return value.append('|').append(totalQuantity).append('|').append(totalAmount.toPlainString()).toString();
    }

    private String lengthPrefixed(String value) {
        String safe = value == null ? "" : value;
        return safe.length() + "#" + safe;
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 不可用", impossible);
        }
    }
}
