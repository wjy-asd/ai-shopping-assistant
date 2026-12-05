package com.example.aixiaogou.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.math.BigDecimal;

import com.example.aixiaogou.common.PlanningConstraintContext;
import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.ActionResult;
import com.example.aixiaogou.dto.CartItemResult;
import com.example.aixiaogou.dto.CartResult;
import com.example.aixiaogou.dto.LogisticsResult;
import com.example.aixiaogou.dto.OrderDetail;
import com.example.aixiaogou.dto.OrderItemResult;
import com.example.aixiaogou.dto.OrderSummary;
import com.example.aixiaogou.dto.ProductResult;
import com.example.aixiaogou.dto.ProductSearchCriteria;
import com.example.aixiaogou.entity.LogisticsEntity;
import com.example.aixiaogou.entity.OrderItemEntity;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.service.CartService;
import com.example.aixiaogou.service.LogisticsService;
import com.example.aixiaogou.service.OrderService;
import com.example.aixiaogou.service.ProductService;
import com.example.aixiaogou.service.PaymentService;
import com.example.aixiaogou.service.AiConfirmationChallengeService;
import com.example.aixiaogou.service.AiChatRequestContextService;
import com.example.aixiaogou.service.ShoppingPlanningService;
import com.example.aixiaogou.dto.ShoppingPlanResult;
import com.example.aixiaogou.dto.PaymentResult;
import com.example.aixiaogou.dto.ProductRecommendationResult;
import com.example.aixiaogou.service.ProductRecommendationService;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;

/** 电商智能购物助手工具集。用户归属统一从 CurrentUserContext 读取。 */
@Component
public class XiaoGouTools {

    private final ProductService productService;
    private final CartService cartService;
    private final LogisticsService logisticsService;
    private final ContentRetriever productRetriever;
    private final OrderService orderService;
    private final PaymentService paymentService;
    private final AiConfirmationChallengeService confirmationChallengeService;
    private final AiChatRequestContextService requestContextService;
    @Autowired(required = false)
    private ShoppingPlanningService shoppingPlanningService;
    @Autowired(required = false)
    private ProductRecommendationService productRecommendationService;

    public XiaoGouTools(ProductService productService, CartService cartService,
                        LogisticsService logisticsService, ContentRetriever productRetriever,
                        OrderService orderService) {
        this(productService, cartService, logisticsService, productRetriever, orderService, null, null,
                new AiChatRequestContextService());
    }

    public XiaoGouTools(ProductService productService, CartService cartService,
                        LogisticsService logisticsService, ContentRetriever productRetriever,
                        OrderService orderService, PaymentService paymentService) {
        this(productService, cartService, logisticsService, productRetriever, orderService, paymentService, null,
                new AiChatRequestContextService());
    }

    @Autowired
    public XiaoGouTools(ProductService productService, CartService cartService,
                        LogisticsService logisticsService, ContentRetriever productRetriever,
                        OrderService orderService, PaymentService paymentService,
                        AiConfirmationChallengeService confirmationChallengeService,
                        AiChatRequestContextService requestContextService) {
        this.productService = productService;
        this.cartService = cartService;
        this.logisticsService = logisticsService;
        this.productRetriever = productRetriever;
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.confirmationChallengeService = confirmationChallengeService;
        this.requestContextService = requestContextService;
    }

    @Tool("搜索商品，可按名称关键字、分类和最低/最高价格组合筛选")
    public List<ProductResult> searchProduct(@P("商品名称关键字，可选") String keyword,
                                             @P("商品分类，可选") String category,
                                             @P("最低价格，可选") BigDecimal minPrice,
                                             @P("最高价格，可选") BigDecimal maxPrice,
                                             @ToolMemoryId String memoryKey) {
        currentUserId(memoryKey);
        return productService.searchAvailable(new ProductSearchCriteria(keyword, category, minPrice, maxPrice))
                .stream().map(this::toProductResult).toList();
    }

    @Tool("按预算、商品类别、使用场景和偏好推荐真实在售商品；后续轮次可省略未变化的条件，绝不能编造商品")
    public ProductRecommendationResult recommendProducts(@P("最高预算，可选") BigDecimal budget,
                                                          @P("商品类别，例如耳机、显示器、手机，可选") String category,
                                                          @P("使用场景，例如学生、办公、游戏、旅行、送礼、家庭，可选") String scenario,
                                                          @P("品牌、颜色、功能、性能等偏好，可选") String preferences,
                                                          @P("返回数量，1到5，默认3") Integer limit,
                                                          @ToolMemoryId String memoryKey) {
        long userId = currentUserId(memoryKey);
        if (productRecommendationService == null) throw new DomainException(503, "商品推荐服务暂不可用");
        return productRecommendationService.recommend(userId + ":" + memoryKey, budget, category,
                scenario, preferences, limit);
    }

    @Tool("按商品ID查询当前真实商品详情；返回数据库中的名称、价格、库存和描述")
    public ProductResult getProductDetail(@P("商品ID") Long productId,
                                          @ToolMemoryId String memoryKey) {
        currentUserId(memoryKey);
        if (productId == null || productId <= 0) throw new DomainException(400, "商品ID无效");
        ProductEntity product = productService.getById(productId);
        if (product == null || Boolean.FALSE.equals(product.getActive())) throw new DomainException(404, "商品不存在或已下架");
        return toProductResult(product);
    }

    @Tool("规划一套预算内的跑步装备；只查询真实商品并返回候选组合，不会自动加购或下单")
    public ShoppingPlanResult planRunningKit(@P("总预算；用户提到总预算时必须传入对应数字") BigDecimal totalBudget,
                                              @P("跑鞋最高价格；用户说跑鞋不能超过/不超过/最高/上限某金额时必须传入该金额，不能传null") BigDecimal shoeMaxPrice,
                                              @ToolMemoryId String memoryKey) {
        currentUserId(memoryKey);
        if (shoppingPlanningService == null) throw new DomainException(503, "购物规划服务暂不可用");
        BigDecimal verifiedBudget = totalBudget == null ? PlanningConstraintContext.totalBudget() : totalBudget;
        BigDecimal verifiedShoeLimit = shoeMaxPrice == null ? PlanningConstraintContext.shoeMaxPrice() : shoeMaxPrice;
        return shoppingPlanningService.planRunningKit(verifiedBudget, verifiedShoeLimit);
    }

    @Tool("把指定商品加入当前用户购物车")
    public CartItemResult addToCart(@P("商品ID") Long productId,
                                    @P("购买数量，默认1") Integer quantity,
                                    @ToolMemoryId String memoryKey) {
        long userId = currentUserId(memoryKey);
        cartService.add(userId, productId, quantity == null ? 1 : quantity);
        return findCartItem(userId, productId);
    }

    @Tool("按订单号查询当前用户的物流信息")
    public LogisticsResult getLogistics(@P("订单号") String orderNo,
                                        @ToolMemoryId String memoryKey) {
        LogisticsEntity logistics = logisticsService.getByOrderNo(currentUserId(memoryKey), orderNo);
        return new LogisticsResult(logistics.getOrderNo(), logistics.getStatus(),
                logistics.getLocation(), logistics.getUpdatedAt());
    }

    @Tool("商品知识检索，当用户询问商品推荐、介绍、对比、评价、优缺点、怎么样等需要依据商品知识库回答的问题时调用")
    public String searchKnowledgeBase(@P("用户关于商品的问题") String query,
                                      @ToolMemoryId String memoryKey) {
        currentUserId(memoryKey);
        List<Content> contents = productRetriever.retrieve(Query.from(query));
        if (contents.isEmpty()) return "知识库中没有找到相关资料。";
        StringBuilder sb = new StringBuilder("为您检索到以下商品资料：\n");
        for (Content c : contents) sb.append("- ").append(c.textSegment().text()).append("\n");
        return sb.toString();
    }

    @Tool("查询当前用户的订单列表，包括订单号、状态、总金额和商品明细")
    public List<OrderSummary> listMyOrders(@ToolMemoryId String memoryKey) {
        return orderService.listByUser(currentUserId(memoryKey)).stream().map(this::toOrderSummary).toList();
    }

    @Tool("查询当前用户指定订单的完整详情")
    public OrderDetail getMyOrderDetail(@P("订单号") String orderNo,
                                        @ToolMemoryId String memoryKey) {
        return toOrderDetail(orderService.getByOrderNo(currentUserId(memoryKey), orderNo));
    }

    @Tool("申请取消当前用户订单的页面确认挑战；只会展示确认卡片，不会取消订单")
    public String requestCancelConfirmation(@P("订单号") String orderNo,
                                            @ToolMemoryId String memoryKey) {
        AiChatRequestContextService.Context context = requireChallengeService(memoryKey);
        confirmationChallengeService.issueCancel(context, orderNo);
        return "已生成订单取消确认卡片。请用户在页面中核对并点击确认；我不能代替用户确认。";
    }

    @Tool("查询当前用户的购物车内容，返回商品、单价、数量和小计")
    public CartResult listMyCart(@ToolMemoryId String memoryKey) {
        return toCartResult(cartService.listByUser(currentUserId(memoryKey)));
    }

    @Tool("修改当前用户购物车中指定商品的最终购买数量，数量必须大于0")
    public CartItemResult updateCartQuantity(@P("商品ID") Long productId,
                                             @P("新的购买数量") Integer newQuantity,
                                             @ToolMemoryId String memoryKey) {
        long userId = currentUserId(memoryKey);
        CartItemResult current = findCartItem(userId, productId);
        cartService.updateQuantity(userId, current.cartId(), newQuantity);
        return findCartItem(userId, productId);
    }

    @Tool("删除当前用户购物车中的指定商品")
    public ActionResult removeCartItem(@P("商品ID") Long productId,
                                       @ToolMemoryId String memoryKey) {
        long userId = currentUserId(memoryKey);
        CartItemResult item = findCartItem(userId, productId);
        cartService.remove(userId, item.cartId());
        return new ActionResult(true, "已从购物车删除「" + item.productName() + "」");
    }

    @Tool("清空当前用户购物车")
    public ActionResult clearMyCart(@ToolMemoryId String memoryKey) {
        cartService.clear(currentUserId(memoryKey));
        return new ActionResult(true, "购物车已清空");
    }

    @Tool("申请购物车结算的页面确认挑战；只会展示确认卡片，不会创建订单")
    public String requestCheckoutConfirmation(@ToolMemoryId String memoryKey) {
        AiChatRequestContextService.Context context = requireChallengeService(memoryKey);
        confirmationChallengeService.issueCheckout(context);
        return "已生成购物车结算确认卡片。请用户在页面中核对并点击确认；我不能代替用户确认。";
    }

    @Tool("查询当前用户支付单状态，不会发起支付")
    public PaymentResult getPaymentStatus(@P("支付单号") String paymentNo,
                                          @ToolMemoryId String memoryKey) {
        return paymentService.get(paymentNo, currentUserId(memoryKey));
    }

    @Tool("申请模拟支付的页面确认挑战；只会展示确认卡片，不会执行支付")
    public String requestPaymentConfirmation(@P("支付单号") String paymentNo,
                                             @ToolMemoryId String memoryKey) {
        AiChatRequestContextService.Context context = requireChallengeService(memoryKey);
        confirmationChallengeService.issuePayment(context, paymentNo);
        return "已生成模拟支付确认卡片。请用户在页面中核对并点击确认；我不能代替用户确认。";
    }

    @Tool("查询当前用户的全部物流记录")
    public List<LogisticsResult> listMyLogistics(@ToolMemoryId String memoryKey) {
        return logisticsService.listByUser(currentUserId(memoryKey)).stream()
                .map(item -> new LogisticsResult(item.getOrderNo(), item.getStatus(),
                        item.getLocation(), item.getUpdatedAt()))
                .toList();
    }

    private long currentUserId(String memoryKey) {
        return requestContextService.require(memoryKey).userId();
    }

    private AiChatRequestContextService.Context requireChallengeService(String memoryKey) {
        if (confirmationChallengeService == null) throw new DomainException(503, "确认服务暂不可用");
        return requestContextService.require(memoryKey);
    }

    private CartItemResult findCartItem(long userId, Long productId) {
        CartResult cart = toCartResult(cartService.listByUser(userId));
        return cart.items().stream().filter(item -> item.productId().equals(productId)).findFirst()
                .orElseThrow(() -> new DomainException(404, "购物车中未找到商品 ID " + productId));
    }

    private ProductResult toProductResult(ProductEntity p) {
        return new ProductResult(p.getId(), p.getName(), p.getCategory(), p.getPrice(), p.getStock(), p.getDescription());
    }

    @SuppressWarnings("unchecked")
    private CartResult toCartResult(Map<String, Object> cart) {
        List<CartItemResult> items = new ArrayList<>();
        List<Map<String, Object>> source = (List<Map<String, Object>>) cart.get("items");
        if (source != null) {
            for (Map<String, Object> item : source) {
                items.add(new CartItemResult(toLong(item.get("cartId")), toLong(item.get("productId")),
                        (String) item.get("productName"), (String) item.get("category"),
                        toBigDecimal(item.get("price")), toInteger(item.get("quantity")),
                        toInteger(item.get("stock")), toBigDecimal(item.get("subtotal"))));
            }
        }
        return new CartResult(items, toInteger(cart.get("totalQuantity")), toBigDecimal(cart.get("totalAmount")));
    }

    @SuppressWarnings("unchecked")
    private OrderSummary toOrderSummary(Map<String, Object> order) {
        return new OrderSummary((String) order.get("orderNo"), (String) order.get("status"),
                toBigDecimal(order.get("totalAmount")), (java.time.LocalDateTime) order.get("createdAt"),
                toOrderItems((List<OrderItemEntity>) order.get("items")));
    }

    @SuppressWarnings("unchecked")
    private OrderDetail toOrderDetail(Map<String, Object> order) {
        return new OrderDetail(toLong(order.get("id")), (String) order.get("orderNo"),
                toLong(order.get("userId")), (String) order.get("status"),
                toBigDecimal(order.get("totalAmount")), (java.time.LocalDateTime) order.get("createdAt"),
                toOrderItems((List<OrderItemEntity>) order.get("items")));
    }

    private List<OrderItemResult> toOrderItems(List<OrderItemEntity> items) {
        if (items == null) return List.of();
        return items.stream().map(item -> new OrderItemResult(item.getProductId(), item.getProductName(),
                item.getPrice(), item.getQuantity(), item.getSubtotal())).toList();
    }

    private Long toLong(Object value) { return value == null ? null : ((Number) value).longValue(); }
    private Integer toInteger(Object value) { return value == null ? null : ((Number) value).intValue(); }
    private BigDecimal toBigDecimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal decimal) return decimal;
        return BigDecimal.valueOf(((Number) value).doubleValue());
    }
}
