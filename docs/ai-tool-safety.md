# AI Tool 安全与交易确认

## 1. 设计目标

LangChain4j Tool Calling 让模型能使用真实电商能力，但模型输出不等于用户授权。项目采用三条边界：

1. Tool 不直接访问数据库，只调用现有业务 Service。
2. 用户身份由 JWT 和服务端上下文确定，不信任 Prompt、模型参数或请求体 `userId`。
3. 结算、取消和模拟支付只能申请确认挑战，不能由模型直接执行。

## 2. Tool 风险分级

| 等级 | 实际 Tool | 控制方式 |
| --- | --- | --- |
| 只读 | 商品搜索/详情/推荐/RAG/规划，购物车/订单/物流/支付状态查询 | 严格身份与资源归属；只返回真实 DTO |
| 低风险写入 | 加购、改数量、删除、清空购物车 | 复用 CartService 的库存、数量、用户锁和审计 |
| 高风险申请 | 申请 checkout、取消订单、模拟支付确认 | 只签发结构化挑战，不包含业务执行方法 |

跑步装备规划负责查询并组合候选，后续加购由独立购物车 Tool 处理。交易授权来自确认卡片触发的独立 JWT 请求。

## 3. 两阶段确认协议

```mermaid
sequenceDiagram
    participant U as 用户
    participant F as Vue 前端
    participant A as Agent
    participant C as 挑战服务
    participant X as 独立确认接口
    participant DB as MySQL

    U->>A: 提出结算/支付/取消需求
    A->>C: 申请挑战
    C->>DB: 写 PENDING、目标、金额、快照和 nonce hash
    C-->>F: 结构化 confirmation
    F-->>U: 展示确认卡片
    U->>F: 点击确认或拒绝
    F->>X: JWT + challengeId + memoryId + nonce
    X->>DB: 锁挑战并校验
    X->>DB: 执行交易或标记 REJECTED
    X-->>F: 结构化结果
```

申请发生在模型 Tool 调用阶段，执行发生在后续独立 HTTP 请求。两者由新的用户点击事件分开；聊天文字、System Prompt 或模型自主 Tool Call 都不能触发 execute。

## 4. 挑战绑定与秘密管理

每个挑战绑定：

- 认证用户 ID。
- 前端会话 `memoryId`。
- 操作类型：CHECKOUT、CANCEL_ORDER 或 PAYMENT。
- 业务目标：购物车、订单号或支付单号。
- 服务端计算的金额与展示摘要。
- 购物车快照版本和 SHA-256 指纹（结算场景）。
- 服务端 requestId、签发时间和 5 分钟有效期。

challengeId 与 nonce 都由安全随机源生成。数据库只保存 nonce 的 SHA-256；明文 nonce 只通过结构化响应交给前端并保存在组件内存，不进入 Prompt、ChatMemory、localStorage 或审计摘要。

聊天和确认响应设置 `Cache-Control: no-store`。日志不记录 JWT、Authorization、nonce、API Key 或完整敏感参数。

## 5. 挑战状态机

```mermaid
stateDiagram-v2
    [*] --> PENDING: 签发
    PENDING --> CONSUMED: 事务成功
    PENDING --> REJECTED: 用户拒绝
    PENDING --> EXPIRED: 超过有效期
    PENDING --> INVALIDATED: 快照或业务状态变化
    CONSUMED --> CONSUMED: 幂等读取已保存结果
```

- `PENDING`：唯一允许开始执行的状态。
- `CONSUMED`：业务事务已提交，并保存结果引用；相同合法重试返回原结果。
- `REJECTED`：用户点击取消，不可再执行。
- `EXPIRED`：超过 5 分钟。
- `INVALIDATED`：购物车、价格、库存、商品状态或目标状态已变化。

错误用户、会话、动作、目标、nonce 或已终止状态都会被拒绝。错误用户不能通过不同错误信息枚举其他人的挑战。

## 6. 购物车快照

结算挑战不信任前端或模型提供的商品、价格、金额和指纹。`CartSnapshotService` 在事务内锁定用户、购物车和商品，生成不可变快照：

- cartId、productId、productName。
- 购买数量。
- 规范化单价与小计。
- 总数量与规范化总金额。
- 稳定排序和 schema version。
- SHA-256 指纹。

执行时再次按相同锁顺序读取并计算。新增/删除商品、数量变化、价格变化、上下架或库存不足会导致指纹/校验失败，挑战转为 `INVALIDATED`，不会创建部分订单。

## 7. 事务、并发与幂等

统一锁顺序：

```text
challenge → user → cart → product → order/payment/logistics/outbox
```

- 挑战通过 `SELECT ... FOR UPDATE` 串行化同一 challengeId 的并发消费。
- 状态转换使用 `PENDING` 条件更新；两个请求只有一个能提交执行。
- 同一用户的 add/update/remove/clear 与 checkout 先锁同一用户行，避免旧快照清掉新加入商品。
- 库存扣减使用“库存足够”条件更新；订单、明细、支付单、物流、购物车与挑战结果在同一事务。
- checkout 另有用户 + 幂等键唯一约束；支付与取消通过待支付状态条件更新竞争。
- 业务已成功但客户端丢失响应时，重复确认返回保存的结果引用，不重复创建订单或产生库存副作用。

## 8. 身份与资源归属

`CurrentUserContext.requireUserId()` 在没有认证身份时直接拒绝，不存在默认用户 1。Tool 的 `ToolMemoryId` 必须与当前用户前缀匹配；订单、购物车、支付和物流 Service 还会校验资源归属。

前端按钮只是交互入口，安全判断全部在后端重做。隐藏按钮不能替代权限校验。

## 9. 前端安全

- confirmation 由聊天接口的结构化字段驱动，不解析模型文字生成按钮。
- nonce 只保存在当前 Vue 组件内存，刷新或新会话后不复用。
- 按钮有 loading 与重复点击保护，但后端仍承担最终一次性保证。
- 模型 Markdown 使用 `marked` 解析后，经 DOMPurify 白名单清洗。
- 浏览器只调用后端，不接触 DashScope API Key。

## 10. 审计与测试证据

Tool AOP 记录 traceId、用户、memoryId、Tool 名称、耗时、成功状态以及长度受限的脱敏摘要；审计写入失败不会改变 Tool 业务结果。

已执行的真实 MySQL 验收包括：

- 同轮模型不能执行交易，独立确认请求可以执行。
- 跨用户、跨会话、错误 nonce、过期与重放拒绝。
- 两个请求并发消费同一挑战，只成功一次。
- 购物车新增、删除、改数量、价格变化后旧挑战失效。
- checkout 期间并发修改不会结算未确认内容。
- 订单支付与取消竞争、重复请求、库存恢复及事务回滚。

确认挑战真实 MySQL 并发测试 10/10、订单/支付/库存并发测试 6/6 通过。默认 `mvn test` 为避免误写本地数据库，会在没有明确隔离环境开关时跳过这些用例。

## 11. 当前边界

- 购物车操作属于低风险写入，仍可由 Tool 直接完成；高风险边界聚焦结算、支付和订单取消。
- 模拟支付不连接真实渠道，没有退款；已支付（待发货）订单禁止取消。
- 当前安全范围覆盖身份校验、交易确认、资源归属、幂等和并发控制；设备指纹、短信验证与反欺诈属于后续风控范围。
- Tool 审计记录用于工程追踪，包含 traceId、耗时、结果状态和脱敏摘要。
