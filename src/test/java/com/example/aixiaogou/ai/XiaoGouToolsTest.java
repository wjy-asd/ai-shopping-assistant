package com.example.aixiaogou.ai;

import static org.mockito.Mockito.*;

import java.math.BigDecimal;

import com.example.aixiaogou.common.PlanningConstraintContext;
import com.example.aixiaogou.dto.CartItemResult;
import com.example.aixiaogou.service.CartService;
import com.example.aixiaogou.service.LogisticsService;
import com.example.aixiaogou.service.OrderService;
import com.example.aixiaogou.service.ProductService;
import com.example.aixiaogou.service.ShoppingPlanningService;
import com.example.aixiaogou.service.AiChatRequestContextService;
import com.example.aixiaogou.service.AiConfirmationChallengeService;
import com.example.aixiaogou.service.PaymentService;
import com.example.aixiaogou.dto.CartResult;
import com.example.aixiaogou.service.ProductRecommendationService;
import com.example.aixiaogou.dto.ProductRecommendationResult;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.List;
import java.util.Map;

@ExtendWith(MockitoExtension.class)
class XiaoGouToolsTest {

    @Mock ProductService productService;
    @Mock CartService cartService;
    @Mock LogisticsService logisticsService;
    @Mock dev.langchain4j.rag.content.retriever.ContentRetriever productRetriever;
    @Mock OrderService orderService;
    @Mock PaymentService paymentService;
    @Mock AiConfirmationChallengeService confirmationChallengeService;
    private final AiChatRequestContextService contexts = new AiChatRequestContextService();
    private static final String MEMORY_KEY = "7:chat-7";

    @AfterEach
    void clearContext() { PlanningConstraintContext.clear(); }

    private XiaoGouTools toolsWithContext() {
        contexts.open(7L, "chat-7", "request-1");
        return new XiaoGouTools(productService, cartService, logisticsService,
                productRetriever, orderService, paymentService, confirmationChallengeService, contexts);
    }

    @Test
    void addToCartUsesRequestUserContext() {
        XiaoGouTools tools = toolsWithContext();
        when(cartService.listByUser(7L)).thenReturn(Map.of("items", List.of(Map.of(
                "cartId", 1L, "productId", 5L, "productName", "测试商品", "category", "测试",
                "price", BigDecimal.TEN, "quantity", 2, "stock", 5, "subtotal", BigDecimal.valueOf(20))),
                "totalQuantity", 2, "totalAmount", BigDecimal.valueOf(20)));

        CartItemResult result = tools.addToCart(5L, 2, MEMORY_KEY);

        assertEquals(5L, result.productId());
        verify(cartService).add(7L, 5L, 2);
    }

    @Test
    void highRiskExecutionMethodsAreNotExposed() {
        var names = java.util.Arrays.stream(XiaoGouTools.class.getDeclaredMethods())
                .map(java.lang.reflect.Method::getName).collect(java.util.stream.Collectors.toSet());
        org.junit.jupiter.api.Assertions.assertFalse(names.contains("checkout"));
        org.junit.jupiter.api.Assertions.assertFalse(names.contains("checkoutInternal"));
        org.junit.jupiter.api.Assertions.assertFalse(names.contains("cancelMyOrder"));
        org.junit.jupiter.api.Assertions.assertFalse(names.contains("cancelMyOrderInternal"));
        org.junit.jupiter.api.Assertions.assertFalse(names.contains("confirmSimulatedPayment"));
    }

    @Test
    void planningToolUsesVerifiedConstraintWhenModelOmitsOptionalArgument() {
        ShoppingPlanningService planning = mock(ShoppingPlanningService.class);
        XiaoGouTools tools = toolsWithContext();
        org.springframework.test.util.ReflectionTestUtils.setField(tools, "shoppingPlanningService", planning);
        PlanningConstraintContext.capture("总预算1000元，其中跑鞋不能超过500元");
        tools.planRunningKit(null, null, MEMORY_KEY);
        verify(planning).planRunningKit(new BigDecimal("1000"), new BigDecimal("500"));
    }

    @Test
    void toolRejectsMissingAuthenticationContext() {
        XiaoGouTools tools = new XiaoGouTools(productService, cartService, logisticsService,
                productRetriever, orderService);
        org.junit.jupiter.api.Assertions.assertThrows(com.example.aixiaogou.common.DomainException.class,
                () -> tools.listMyCart("missing"));
        verifyNoInteractions(cartService);
    }

    @Test
    void recommendationToolUsesAuthenticatedConversationScope() {
        ProductRecommendationService recommendation = mock(ProductRecommendationService.class);
        when(recommendation.recommend(anyString(), any(), any(), any(), any(), any()))
                .thenReturn(new ProductRecommendationResult(BigDecimal.valueOf(500), "耳机", "学生",
                        "降噪", List.of(), "没有符合条件的候选"));
        XiaoGouTools tools = toolsWithContext();
        org.springframework.test.util.ReflectionTestUtils.setField(tools, "productRecommendationService", recommendation);

        tools.recommendProducts(BigDecimal.valueOf(500), "耳机", "学生", "降噪", 3, MEMORY_KEY);

        verify(recommendation).recommend("7:" + MEMORY_KEY, BigDecimal.valueOf(500),
                "耳机", "学生", "降噪", 3);
    }

    @Test
    void productDetailRejectsInvalidModelArgumentBeforeDatabaseAccess() {
        XiaoGouTools tools = toolsWithContext();
        org.junit.jupiter.api.Assertions.assertThrows(com.example.aixiaogou.common.DomainException.class,
                () -> tools.getProductDetail(-1L, MEMORY_KEY));
        verifyNoInteractions(productService);
    }
}
