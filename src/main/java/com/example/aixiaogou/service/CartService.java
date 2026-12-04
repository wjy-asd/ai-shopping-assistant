package com.example.aixiaogou.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.entity.CartEntity;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.mapper.CartMapper;
import com.example.aixiaogou.mapper.UserMapper;
import com.example.aixiaogou.common.DomainException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 购物车服务。
 */
@Service
public class CartService {

    private final CartMapper cartMapper;
    private final ProductService productService;
    private final UserMapper userMapper;

    public CartService(CartMapper cartMapper, ProductService productService, UserMapper userMapper) {
        this.cartMapper = cartMapper;
        this.productService = productService;
        this.userMapper = userMapper;
    }

    /** 用户购物车列表（关联商品信息，含汇总） */
    public Map<String, Object> listByUser(Long userId) {
        List<CartEntity> carts = cartMapper.selectList(
                new LambdaQueryWrapper<CartEntity>()
                        .eq(CartEntity::getUserId, userId)
                        .orderByDesc(CartEntity::getCreatedAt));

        List<Map<String, Object>> items = new ArrayList<>();
        int totalQuantity = 0;
        double totalAmount = 0;

        for (CartEntity cart : carts) {
            ProductEntity product = productService.getById(cart.getProductId());
            if (product == null) continue;

            double subtotal = product.getPrice().doubleValue() * cart.getQuantity();
            Map<String, Object> item = new HashMap<>();
            item.put("cartId", cart.getId());
            item.put("productId", product.getId());
            item.put("productName", product.getName());
            item.put("category", product.getCategory());
            item.put("price", product.getPrice());
            item.put("quantity", cart.getQuantity());
            item.put("stock", product.getStock());
            item.put("subtotal", subtotal);
            items.add(item);

            totalQuantity += cart.getQuantity();
            totalAmount += subtotal;
        }

        Map<String, Object> result = new HashMap<>();
        result.put("items", items);
        result.put("totalQuantity", totalQuantity);
        result.put("totalAmount", totalAmount);
        return result;
    }

    /** 加入购物车：已有同商品则累加数量 */
    @Transactional
    public CartEntity add(Long userId, Long productId, Integer quantity) {
        if (userId == null || userId <= 0) {
            throw new DomainException(400, "用户 ID 无效");
        }
        if (productId == null) {
            throw new DomainException(400, "商品 ID 不能为空");
        }
        if (quantity == null || quantity <= 0) {
            throw new DomainException(400, "购买数量必须大于 0");
        }
        lockUser(userId);
        ProductEntity product = productService.getAuthoritativeById(productId);
        if (product == null) {
            throw new DomainException(404, "商品不存在：" + productId);
        }
        if (Boolean.FALSE.equals(product.getActive())) {
            throw new DomainException(409, "商品已下架，不能加入购物车");
        }
        CartEntity existing = cartMapper.selectOne(
                new LambdaQueryWrapper<CartEntity>()
                        .eq(CartEntity::getUserId, userId)
                        .eq(CartEntity::getProductId, productId));
        int targetQuantity = quantity + (existing == null ? 0 : existing.getQuantity());
        if (targetQuantity > product.getStock()) {
            throw new DomainException(400, "库存不足，商品「" + product.getName()
                    + "」当前库存仅剩 " + product.getStock() + " 件");
        }
        if (existing != null) {
            existing.setQuantity(targetQuantity);
            cartMapper.updateById(existing);
            return existing;
        }
        CartEntity cart = new CartEntity();
        cart.setUserId(userId);
        cart.setProductId(productId);
        cart.setQuantity(quantity);
        cart.setCreatedAt(LocalDateTime.now());
        cartMapper.insert(cart);
        return cart;
    }

    /** 修改数量 */
    @Transactional
    public void updateQuantity(Long userId, Long id, Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new DomainException(400, "购物车数量必须大于 0");
        }
        lockUser(userId);
        CartEntity cart = cartMapper.selectById(id);
        if (cart == null) {
            throw new DomainException(404, "购物车记录不存在：" + id);
        }
        if (!cart.getUserId().equals(userId)) {
            throw new DomainException(403, "无权修改其他用户的购物车");
        }
        ProductEntity product = productService.getAuthoritativeById(cart.getProductId());
        if (product == null) {
            throw new DomainException(404, "购物车中的商品不存在：" + cart.getProductId());
        }
        if (Boolean.FALSE.equals(product.getActive())) {
            throw new DomainException(409, "商品已下架，不能修改购买数量");
        }
        if (quantity > product.getStock()) {
            throw new DomainException(400, "库存不足，商品「" + product.getName()
                    + "」当前库存仅剩 " + product.getStock() + " 件");
        }
        cart.setQuantity(quantity);
        cartMapper.updateById(cart);
    }

    /** 删除单条 */
    @Transactional
    public void remove(Long userId, Long id) {
        lockUser(userId);
        CartEntity cart = cartMapper.selectById(id);
        if (cart == null) {
            throw new DomainException(404, "购物车记录不存在：" + id);
        }
        if (!cart.getUserId().equals(userId)) {
            throw new DomainException(403, "无权删除其他用户的购物车商品");
        }
        cartMapper.deleteById(id);
    }

    /** 清空用户购物车 */
    @Transactional
    public void clear(Long userId) {
        lockUser(userId);
        cartMapper.delete(
                new LambdaQueryWrapper<CartEntity>().eq(CartEntity::getUserId, userId));
    }

    private void lockUser(Long userId) {
        if (userId == null || userId <= 0 || userMapper.selectByIdForUpdate(userId) == null) {
            throw new DomainException(401, "认证用户不存在");
        }
    }

}
