package com.example.aixiaogou.service;

import java.util.List;
import java.math.BigDecimal;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.ProductSearchCriteria;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.event.ProductCatalogChangedEvent;
import com.example.aixiaogou.mapper.ProductMapper;

import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 商品服务：商品列表与关键字搜索（供 REST 接口与大模型工具共用）。
 */
@Service
public class ProductService {

    private final ProductMapper productMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final ProductCacheService productCacheService;

    public ProductService(ProductMapper productMapper, ApplicationEventPublisher eventPublisher,
                          ProductCacheService productCacheService) {
        this.productMapper = productMapper;
        this.eventPublisher = eventPublisher;
        this.productCacheService = productCacheService;
    }

    /** 全部商品 */
    public List<ProductEntity> listProducts() {
        return search(new ProductSearchCriteria(null, null, null, null));
    }

    /** 按 ID 查询 */
    public ProductEntity getById(Long id) {
        if (id == null) return null;
        ProductEntity cached = productCacheService == null ? null : productCacheService.getById(id);
        if (cached != null) return cached;
        ProductEntity product = productMapper.selectById(id);
        if (productCacheService != null && product != null) productCacheService.putById(product);
        return product;
    }

    /** 交易与购物车校验必须绕过 Redis，以 MySQL 为唯一权威来源。 */
    public ProductEntity getAuthoritativeById(Long id) {
        return id == null ? null : productMapper.selectById(id);
    }

    /** AI 检索/推荐只允许使用已上架且有库存的真实商品。 */
    public List<ProductEntity> listAvailableProducts() {
        return searchInternal(new ProductSearchCriteria(null, null, null, null), true);
    }

    /** 推荐请求直接读取 MySQL，避免缓存窗口内返回旧价格或旧库存。 */
    public List<ProductEntity> listAvailableProductsFresh() {
        return productMapper.selectList(new LambdaQueryWrapper<ProductEntity>()
                .eq(ProductEntity::getActive, true)
                .gt(ProductEntity::getStock, 0));
    }

    /** 按名称/分类关键字模糊搜索 */
    public List<ProductEntity> search(String keyword) {
        return search(new ProductSearchCriteria(keyword, null, null, null));
    }

    /** 按名称、分类和可选价格区间组合搜索。 */
    public List<ProductEntity> search(ProductSearchCriteria criteria) {
        return searchInternal(criteria, false);
    }

    public List<ProductEntity> searchAvailable(ProductSearchCriteria criteria) {
        return searchInternal(criteria, true);
    }

    private List<ProductEntity> searchInternal(ProductSearchCriteria criteria, boolean requireStock) {
        ProductSearchCriteria actual = criteria == null
                ? new ProductSearchCriteria(null, null, null, null) : criteria;
        BigDecimal minPrice = actual.minPrice();
        BigDecimal maxPrice = actual.maxPrice();
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new DomainException(400, "最低价格不能高于最高价格");
        }

        String cacheKey = (requireStock ? "available|" : "catalog|") + cacheKey(actual);
        if (productCacheService != null) {
            List<ProductEntity> cached = productCacheService.get(cacheKey);
            if (cached != null) return cached;
        }

        LambdaQueryWrapper<ProductEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ProductEntity::getActive, true);
        if (requireStock) wrapper.gt(ProductEntity::getStock, 0);
        if (actual.keyword() != null && !actual.keyword().isBlank()) {
            String keyword = actual.keyword();
            wrapper.and(w -> {
                w.like(ProductEntity::getName, keyword).or().like(ProductEntity::getCategory, keyword);
                // 用户常说“适合跑步的鞋/跑步鞋”，而目录可能使用“跑鞋”或“运动鞋”。
                // 只扩展这一组明确业务同义词，仍由 SQL 价格条件做最终约束。
                if (keyword.contains("跑步") || keyword.contains("跑鞋")) {
                    w.or().like(ProductEntity::getName, "跑鞋")
                            .or().like(ProductEntity::getName, "跑步鞋")
                            .or().eq(ProductEntity::getCategory, "运动鞋");
                }
            });
        }
        if (actual.category() != null && !actual.category().isBlank()) {
            String category = actual.category();
            if (category.contains("跑步") || category.contains("跑鞋")) {
                wrapper.and(w -> w.like(ProductEntity::getName, "跑鞋")
                        .or().like(ProductEntity::getName, "跑步鞋")
                        .or().eq(ProductEntity::getCategory, "运动鞋"));
            } else {
                wrapper.eq(ProductEntity::getCategory, category);
            }
        }
        if (minPrice != null) wrapper.ge(ProductEntity::getPrice, minPrice);
        if (maxPrice != null) wrapper.le(ProductEntity::getPrice, maxPrice);
        List<ProductEntity> products = productMapper.selectList(wrapper);
        if (productCacheService != null) productCacheService.put(cacheKey, products);
        return products;
    }

    /** 商品目录新增入口；保存成功后使 RAG 索引失效。 */
    public ProductEntity create(ProductEntity product) {
        validateProduct(product);
        productMapper.insert(product);
        eventPublisher.publishEvent(new ProductCatalogChangedEvent());
        return product;
    }

    /** 商品目录修改入口；保存成功后使 RAG 索引失效。 */
    public ProductEntity update(ProductEntity product) {
        if (product == null || product.getId() == null || productMapper.selectById(product.getId()) == null) {
            throw new DomainException(404, "商品不存在");
        }
        validateProduct(product);
        productMapper.updateById(product);
        eventPublisher.publishEvent(new ProductCatalogChangedEvent());
        return product;
    }

    /** 商品目录删除入口；删除成功后使 RAG 索引失效。 */
    public void deleteById(Long id) {
        if (id == null || productMapper.selectById(id) == null) {
            throw new DomainException(404, "商品不存在：" + id);
        }
        productMapper.deleteById(id);
        eventPublisher.publishEvent(new ProductCatalogChangedEvent());
    }

    private void validateProduct(ProductEntity product) {
        if (product == null || product.getName() == null || product.getName().isBlank()
                || product.getCategory() == null || product.getCategory().isBlank()
                || product.getPrice() == null || product.getPrice().signum() < 0
                || product.getStock() == null || product.getStock() < 0) {
            throw new DomainException(400, "商品参数不合法");
        }
        if (product.getActive() == null) product.setActive(true);
    }

    private String cacheKey(ProductSearchCriteria criteria) {
        return String.join("|", value(criteria.keyword()), value(criteria.category()),
                value(criteria.minPrice()), value(criteria.maxPrice()));
    }

    private String value(Object value) {
        return value == null ? "_" : value.toString().trim().toLowerCase();
    }
}
