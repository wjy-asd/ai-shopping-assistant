# AI 小购｜电商智能购物助手

基于 **Java 21、Spring Boot 3.2.6、Vue 3 与 LangChain4j** 构建的全栈电商 AI 应用。项目先实现商品、购物车、订单、模拟支付和物流等基础业务，再把大模型接入同一套受控 Service，让用户可以用自然语言查询真实商品、连续调整推荐条件、操作购物车，并在独立确认后执行高风险交易。

它不是把普通接口包装成聊天窗口：模型负责理解意图、选择 Tool 和组织回复，MySQL 与后端业务层负责身份、金额、库存、状态和事务；模型不能直接访问数据库，也不能代替用户确认结算、支付或取消订单。

> 适合作为 Java 后端、AI 应用、AI Agent 与 Vue 全栈方向的工程实践项目。仓库中的截图、指标和功能描述均对应现有源码或已留存的真实验证记录。

## 目录

- [项目亮点](#项目亮点)
- [功能总览](#功能总览)
- [电商业务功能](#电商业务功能)
- [AI 智能购物](#ai-智能购物)
- [Agent Tool Calling](#agent-tool-calling)
- [商品 RAG](#商品-rag)
- [交易安全设计](#交易安全设计)
- [后端工程能力](#后端工程能力)
- [系统架构](#系统架构)
- [技术栈](#技术栈)
- [真实运行截图](#真实运行截图)
- [快速开始](#快速开始)
- [测试与验证](#测试与验证)
- [源码与文档入口](#源码与文档入口)
- [项目边界](#项目边界)

## 项目亮点

| 业务问题 | 项目实现 | 可核查证据 |
| --- | --- | --- |
| 大模型容易编造商品 | 候选来自 MySQL 可售商品；规则推荐与 RAG 都以真实目录为事实源 | `ProductRecommendationService`、`ProductRetriever` |
| Tool 可能越权操作 | JWT 建立服务端身份，Tool 统一从认证上下文读取用户，业务 Service 再校验资源归属 | `CurrentUserContext`、`XiaoGouTools` |
| 模型不能获得交易授权 | 高风险 Tool 只能申请挑战；用户必须在前端卡片发起独立 JWT 请求 | `AiConfirmationChallengeService`、`AiConfirmationController` |
| 确认后购物车可能变化 | 服务端生成规范化快照与 SHA-256 指纹，执行时锁定并重算 | `CartSnapshotService`、`AiTransactionConfirmationService` |
| 重复请求与并发竞态 | 幂等键、行锁、条件更新和一次性挑战共同保护订单、支付与库存 | `OrderService`、`PaymentService`、V6/V8 迁移 |
| 缓存或消息组件故障 | MySQL 始终是事实源；Redis 可降级，Outbox 与 RabbitMQ 只承载非核心审计链路 | `ProductCacheService`、`OrderEventOutboxService` |
| AI 调用难追踪 | traceId、Tool 名称、耗时、成功状态与脱敏摘要写入审计表 | `AiToolAuditAspect`、`AiToolAuditController` |

## 功能总览

项目由两部分组成，但共用同一套用户、商品、订单和权限模型：

1. **电商业务系统**：注册登录、商品筛选、购物车、结算、订单、模拟支付、库存与物流。
2. **AI 智能购物系统**：自然语言需求理解、多轮推荐、商品 RAG、LangChain4j Tool Calling、购物车操作与交易确认。

```mermaid
flowchart LR
    U[用户] --> WEB[Vue 3 电商页面]
    U --> CHAT[AI 智能购物助手]
    WEB --> API[Spring Boot REST API]
    CHAT --> AGENT[LangChain4j Agent]
    AGENT --> TOOL[受控业务 Tools]
    TOOL --> SVC[同一套业务 Service]
    API --> SVC
    SVC --> DB[(MySQL 业务事实)]
```

## 电商业务功能

| 模块 | 用户可完成的操作 | 关键约束 |
| --- | --- | --- |
| 用户与权限 | 注册、登录、保持登录状态 | BCrypt 哈希；JWT 认证；不信任前端或模型传入的 `userId` |
| 商品 | 列表、详情、关键词、分类与价格区间筛选 | 上下架、库存与可售状态校验 |
| 购物车 | 查看、添加、改数量、删除、清空，计算小计和总额 | 数量与库存校验；同用户写入使用一致的数据库锁 |
| 订单 | 购物车结算、订单列表、详情、取消待支付订单 | 服务器端金额；订单明细、库存、物流和清车受事务保护 |
| 模拟支付 | 创建/查询支付单、模拟确认、回调状态处理 | 不连接真实支付平台；支付与取消竞争待支付状态 |
| 物流 | 按订单查询、查看个人物流记录与更新时间 | Service 层校验订单归属 |

取消规则有意保持严格：**待支付订单可取消并恢复一次库存；待发货代表模拟支付已成功，在没有退款流程时禁止取消。**

## AI 智能购物

### 自然语言需求与多轮调整

用户可以直接提出“推荐 500 元以内的耳机”“适合大学生使用的手机”或“预算 1000 元搭配一套跑步装备”。模型提取预算、类别、场景和偏好，再调用真实查询工具。

`ChatMemory` 让后续轮次可以沿用条件：先询问 500 元以内的耳机，再补充“适合通勤”“续航更好”，最后询问某个候选的详情。后端使用 `userId:memoryId` 隔离会话；默认内存保存，可选 MongoDB 持久化。前端本地会话也按登录用户隔离。

### 商品推荐

推荐服务先按预算、类别和可售状态筛选 MySQL 商品，再对商品名称、分类、描述、使用场景和偏好做可解释的规则评分与排序，返回价格、库存和推荐理由。它是工程化的条件筛选与规则推荐，**不是训练得到的推荐模型**。

### 跑步装备规划 MVP

专项规划工具读取总预算和跑鞋价格上限，组合真实在售跑鞋与服装并计算总额。它只返回满足约束的候选组合，不会自动加购或下单；当前是有限范围 MVP，不是通用规划系统。

## Agent Tool Calling

LangChain4j 把下列方法注册为结构化 Tool。模型选择 Tool，Tool 取得当前认证用户，再调用现有 Service；数据库规则不会搬进 Prompt，也不会由模型自行决定。

| 分类 | 实际 Tool | 风险与行为 |
| --- | --- | --- |
| 商品 | `searchProduct`、`getProductDetail`、`recommendProducts` | 只查询真实可售商品 |
| 商品知识与规划 | `searchKnowledgeBase`、`planRunningKit` | RAG 检索；规划只返回候选 |
| 购物车 | `listMyCart`、`addToCart`、`updateCartQuantity`、`removeCartItem`、`clearMyCart` | 调用 CartService；仍执行身份、库存与锁校验 |
| 订单 | `listMyOrders`、`getMyOrderDetail` | 仅访问当前用户订单 |
| 物流与支付状态 | `getLogistics`、`listMyLogistics`、`getPaymentStatus` | 只读且校验资源归属 |
| 高风险申请 | `requestCheckoutConfirmation`、`requestCancelConfirmation`、`requestPaymentConfirmation` | **只签发确认挑战，不执行交易** |

模型侧没有 checkout、取消或支付的直接执行 Tool；这些操作只能由确认卡片对应的独立 HTTP 接口触发。

## 商品 RAG

```mermaid
flowchart LR
    P[(MySQL 可售商品)] --> TXT[标准化商品文本]
    TXT --> EMB[text-embedding-v3 / 1024维]
    EMB --> IDX[内存或 MongoDB 向量持久化]
    Q[用户问题] --> QE[查询 Embedding]
    QE --> HY[余弦相似度 80% + 词法重合 20%]
    IDX --> HY
    HY --> TOP[Top-K / no-answer 门槛]
    TOP --> LLM[qwen4-max 组织回复]
```

- 商品名称、分类、价格、库存和描述组成检索文本。
- 索引记录 Embedding 模型、维度、配置版本和商品文本版本；版本不兼容时安全重建。
- 商品经 Service 新增、修改或上下架后，提交后事件让缓存与索引失效，下一次检索增量刷新。
- MongoDB 模式可复用已保存的向量；默认内存模式可在最少依赖下启动。
- no-answer 由词法锚点与最高混合分数门槛共同控制，但尚不是经过充分标注验证的通用拒答分类器。

固定 20 题的真实 Retriever 评估结果如下。16 题有期望商品，另外 4 题用于观察无答案行为；`no-answer accuracy` 未计算，因此不作准确率宣传。

| 指标 | 实测结果 |
| --- | ---: |
| Recall@1 | 0.5000 |
| Recall@3 | 0.5625 |
| Hit@3 | 0.6250 |
| 无答案问题 | 4（准确率未计算） |

评估集、条件与限制见 [RAG 评估说明](docs/rag-evaluation.md)。

## 交易安全设计

### 模型申请，用户授权

```mermaid
sequenceDiagram
    participant U as 用户
    participant V as Vue 确认卡片
    participant A as LangChain4j Agent
    participant C as 确认挑战服务
    participant X as 交易协调服务
    participant DB as MySQL

    U->>A: 帮我结算购物车
    A->>C: 只申请 CHECKOUT 挑战
    C->>DB: 保存 PENDING 挑战、快照指纹与 nonce 摘要
    C-->>V: 结构化确认元数据
    V-->>U: 展示商品、数量和金额
    U->>V: 点击确认
    V->>X: 独立 JWT 请求
    X->>DB: 锁 challenge → user → cart → product
    X->>X: 校验用户/会话/动作/目标/有效期并重算快照
    X->>DB: 执行业务并保存 CONSUMED 结果
    X-->>V: 返回结果；网络重试可复用
```

- 挑战有效期 5 分钟，与用户、会话、操作、业务目标和金额绑定。
- nonce 只在前端组件内存短暂保存；MySQL 只保存 SHA-256 摘要。
- `SELECT ... FOR UPDATE`、状态条件更新与唯一约束保证一次消费。
- 购物车新增、删除、改数量、价格变化、下架或库存不足会让旧挑战失效。
- 结算使用服务端不可变快照；不接受前端或模型传入的商品清单、价格、总额或指纹。
- 已成功提交但响应丢失时，重复请求返回保存的结果引用，不重复创建订单。

完整状态机和威胁边界见 [AI Tool 安全说明](docs/ai-tool-safety.md)。

## 后端工程能力

- **事务与锁**：订单、明细、支付单、物流、库存、购物车与挑战在明确的 Spring 事务边界内协作；统一锁顺序降低死锁与快照竞态。
- **幂等与状态竞争**：checkout 幂等键、挑战一次消费、支付/取消条件更新、库存原子扣减与一次恢复。
- **Redis Cache-Aside**：商品读取缓存使用版本命名空间 O(1) 失效；连接或序列化异常时回退 MySQL。
- **Transactional Outbox**：订单事务同时写 Outbox；可选 RabbitMQ 异步发布非核心审计事件，消费者用数据库记录去重。
- **安全**：BCrypt、JWT、资源归属验证、严格用户上下文、DOMPurify 清洗模型 Markdown、模型凭据只留后端。
- **可观测性**：Actuator 暴露 health/info/metrics/prometheus；traceId 贯穿请求，Tool 审计记录耗时、成功/失败和脱敏摘要。
- **数据库演进**：Flyway 管理表结构；`init.sql` 仅保留给旧环境的兼容初始化。

## 系统架构

项目是模块化单体，不把尚未发生的微服务拆分包装成现状。

```mermaid
flowchart TB
    subgraph Browser[浏览器]
        Vue[Vue 3 / Element Plus]
        Safe[JWT、用户级本地会话、DOMPurify]
    end

    subgraph App[Spring Boot 模块化单体]
        API[Controller / DTO]
        Sec[Spring Security / JWT]
        Biz[商品、购物车、订单、支付、物流 Service]
        Agent[LangChain4j Agent / Tools / ChatMemory]
        Rag[商品 RAG / 规则推荐]
        Confirm[确认挑战 / 快照 / 交易协调]
        Obs[Actuator / Tool Audit / traceId]
        Outbox[Transactional Outbox]
    end

    subgraph Data[数据与外部组件]
        MySQL[(MySQL 8.x)]
        Redis[(Redis 7 可选缓存)]
        Mongo[(MongoDB 7 可选记忆/向量)]
        Qwen[阿里云百炼]
        MQ[RabbitMQ 3.13 可选]
    end

    Vue --> API --> Sec --> Biz --> MySQL
    API --> Agent --> Qwen
    Agent --> Biz
    Agent --> Rag --> Qwen
    API --> Confirm --> Biz
    Biz <--> Redis
    Agent <--> Mongo
    Rag <--> Mongo
    Biz --> Outbox -.-> MQ
    API --> Obs
```

## 技术栈

| 分组 | 技术与实际版本/用途 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.2.6、Spring MVC、Spring Security、MyBatis-Plus 3.5.11、Maven 3.9+ |
| 认证 | JJWT 0.12.6、BCrypt、用户资源归属校验 |
| 前端 | Vue 3.5、Vite 5.3、Vue Router 4、Element Plus 2.7、Axios、marked、DOMPurify |
| AI 应用 | LangChain4j 1.0.0-beta3、qwen4-max、text-embedding-v3、Tool Calling、ChatMemory、RAG |
| 数据 | MySQL 8.x（必需）；Redis 7、MongoDB 7（可选） |
| 消息与工程 | RabbitMQ 3.13（可选）、Transactional Outbox、Flyway、Actuator、Prometheus、Grafana、JUnit 5 |
| 容器 | 后端构建/运行使用 Temurin 21；前端构建使用 Node 20，Nginx 1.27 提供静态资源 |

## 真实运行截图

以下 7 张截图来自真实前后端、真实 `qwen4-max` 调用和隔离测试库；使用合成账号与数据，不含生产凭据。

### 1. 商品列表与筛选

![商品列表](docs/images/商品列表.png)

### 2. AI 查询真实商品

模型调用只读 Tool，名称、价格与库存来自数据库。

![AI 商品工具查询](docs/images/AI商品查询.png)

### 3. 多轮预算推荐

第二轮沿用上一轮商品上下文和预算条件，没有修改交易数据。

![AI 多轮推荐](docs/images/AI多轮推荐.png)

### 4. AI 操作购物车

模型通过真实 Tool Calling 加购合成商品，购物车页面展示数据库中的数量、单价和合计。

![AI 智能购物车](docs/images/AI智能购物车.png)

### 5. 高风险交易确认卡片

后端真实签发确认挑战；截图时没有点击最终确认，因此没有创建订单、支付或扣减库存。

![AI 交易确认卡片](docs/images/AI交易确认卡片.png)

### 6. 我的订单

![我的订单](docs/images/我的订单.png)

### 7. 物流查询

![物流查询](docs/images/物流查询.png)

登录页、商品详情/搜索结果和 AI Tool 审计页目前没有经过公开检查的截图，仓库不使用设计稿或网络图片补位；补拍清单见 [截图说明](docs/images/README.md)。

## 快速开始

### 环境要求

- JDK 21+、Maven 3.9+
- Node.js 18+（容器前端构建固定 Node 20）
- MySQL 8.x
- AI 功能需要可用的阿里云百炼 Key
- Redis、MongoDB、RabbitMQ 均为可选组件

### 1. 配置

复制 `.env.example` 为根目录 `.env`，填写本机值。Spring Boot 通过 `spring.config.import=optional:file:.env[.properties]` 读取；`.env` 已被 Git 忽略，前端不读取百炼 Key。

```properties
MYSQL_URL=jdbc:mysql://localhost:3306/ai_xiaogou?serverTimezone=Asia/Shanghai
MYSQL_USERNAME=root
MYSQL_PASSWORD=change-me
JWT_SECRET=replace-with-at-least-32-random-characters
DASHSCOPE_API_KEY=replace-with-your-dashscope-api-key
AI_MEMORY_STORE=in-memory
RAG_VECTOR_STORE=in-memory
MQ_ENABLED=false
```

### 2. 初始化与启动

新数据库建议设置 `FLYWAY_ENABLED=true`，由应用执行 `src/main/resources/db/migration/`。

```bash
# 后端
mvn spring-boot:run

# 前端（另一个终端）
cd frontend
npm install
npm run dev
```

- 前端：`http://localhost:5173`
- 后端：`http://localhost:8080`
- 健康检查：`http://localhost:8080/actuator/health`

Docker Compose、可选组件和真实集成测试开关见 [运行说明](docs/运行说明.md)。

## 测试与验证

| 验证项 | 真实记录 |
| --- | --- |
| Maven 默认套件 | 118 项：95 通过、0 失败、23 按环境开关跳过 |
| 订单/支付/库存 MySQL 并发测试 | 6 / 6 通过 |
| AI 确认挑战 MySQL 并发测试 | 10 / 10 通过 |
| qwen4-max、Embedding、RAG、Redis、MongoDB 外部集成 | 7 / 7 通过 |
| 前端用户级聊天存储隔离 | 1 / 1 通过 |
| 前端生产构建 | 1686 个模块构建成功 |
| 浏览器登录、推荐、购物车、确认卡片 | 真实联调通过 |
| 隔离环境结算、模拟支付、库存与物流 | 完整链路通过 |

默认套件中的 23 项不是失败：16 项要求显式指定隔离 MySQL 数据库，7 项要求真实模型/Redis/MongoDB 等外部条件。它们已在相应隔离环境单独执行，不能用 Mock 或 H2 冒充真实验收。

常用验证命令：

```bash
mvn test
cd frontend
npm test
npm run build
```

## 源码与文档入口

| 想了解的内容 | 入口 |
| --- | --- |
| REST API | `src/main/java/com/example/aixiaogou/controller/` |
| 订单、支付、购物车事务 | `src/main/java/com/example/aixiaogou/service/` |
| Agent 与全部 Tools | `src/main/java/com/example/aixiaogou/ai/` |
| 挑战、快照与交易协调 | `AiConfirmationChallengeService`、`CartSnapshotService`、`AiTransactionConfirmationService` |
| 数据库锁与条件更新 | `src/main/java/com/example/aixiaogou/mapper/` |
| 表结构演进 | `src/main/resources/db/migration/` |
| Vue 页面与状态 | `frontend/src/views/`、`frontend/src/store/` |
| 功能全景 | [功能说明](docs/功能说明.md) |
| 架构与数据流 | [技术架构说明](docs/技术架构说明.md) |
| 安装与运行 | [运行说明](docs/运行说明.md) |
| AI 风险边界 | [AI Tool 安全说明](docs/ai-tool-safety.md) |
| RAG 评估 | [RAG 评估说明](docs/rag-evaluation.md) |

## 项目边界

- 当前是模块化单体，并非已经完成微服务拆分。
- 支付是演示用状态机，不连接真实支付渠道，也没有退款流程。
- 聊天接口为非流式响应。
- 商品 RAG 面向当前目录规模，向量计算与排序在 Java 进程完成，没有使用专用向量数据库。
- 推荐采用条件过滤与规则评分，不是机器学习推荐模型。
- 跑步装备规划是有限范围 MVP。
- 用户体系没有验证码、找回密码和生产级风控。
- Prometheus/Grafana 有 Compose 配置，但不等同于生产监控平台已经部署。
- Flyway 9.22.3 在 MySQL 8.4 下会提示版本验证警告；迁移已真实运行验证，但依赖尚未升级。
- 仓库未声明开源 License；公开可见不等于授予复用许可。
