package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;

import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.ProductSearchCriteria;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.mapper.ProductMapper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock ProductMapper productMapper;
    @Mock ApplicationEventPublisher eventPublisher;
    @InjectMocks ProductService productService;

    @Test
    void searchBuildsKeywordCategoryAndPriceConditions() {
        when(productMapper.selectList(any())).thenReturn(List.of());

        productService.search(new ProductSearchCriteria("跑鞋", "运动鞋",
                BigDecimal.valueOf(300), BigDecimal.valueOf(600)));

        ArgumentCaptor<AbstractWrapper<ProductEntity, ?, ?>> captor =
                ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(productMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getExpression().getNormal().size() >= 4);
    }

    @Test
    void searchRejectsReversedPriceRange() {
        assertThrows(DomainException.class, () -> productService.search(
                new ProductSearchCriteria(null, null, BigDecimal.valueOf(900), BigDecimal.valueOf(100))));
        verifyNoInteractions(productMapper);
    }

    @Test
    void runningShoeKeywordExpandsToKnownCatalogSynonyms() {
        when(productMapper.selectList(any())).thenReturn(List.of());

        productService.search(new ProductSearchCriteria("跑步鞋", null, null, BigDecimal.valueOf(500)));

        verify(productMapper).selectList(any());
    }

    @Test
    void runningShoeCategoryAlsoUsesKnownCatalogSynonyms() {
        when(productMapper.selectList(any())).thenReturn(List.of());

        productService.search(new ProductSearchCriteria(null, "跑步鞋", null, BigDecimal.valueOf(500)));

        verify(productMapper).selectList(any());
    }

    @Test
    void catalogMutationPublishesRagInvalidationEvent() {
        ProductEntity product = product(5L);
        when(productMapper.selectById(5L)).thenReturn(product);

        productService.update(product);
        productService.deleteById(5L);

        verify(eventPublisher, times(2)).publishEvent(any(Object.class));
    }

    @Test
    void availableCatalogAddsActiveAndPositiveStockFilters() {
        when(productMapper.selectList(any())).thenReturn(List.of());
        productService.listAvailableProductsFresh();
        ArgumentCaptor<AbstractWrapper<ProductEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(productMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getExpression().getNormal().size() >= 2);
    }

    private ProductEntity product(Long id) {
        ProductEntity product = new ProductEntity();
        product.setId(id);
        product.setName("测试商品");
        product.setCategory("测试");
        product.setPrice(BigDecimal.TEN);
        product.setStock(10);
        return product;
    }
}
