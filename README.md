# 电商智能购物助手

## 项目简介

电商智能购物助手是基于 **Java 21、Spring Boot 3.2.6、Vue 3 与 LangChain4j** 构建的全栈电商应用。系统包含注册登录、商品检索、购物车、订单、模拟支付、库存和物流等业务，并接入大语言模型、Agent Tool Calling、商品 RAG 与 ChatMemory，使用户可以通过自然语言完成商品查询、连续调整推荐条件、操作购物车和申请交易确认。

模型负责需求理解、工具选择和回复组织；MySQL 与后端业务层负责用户身份、商品数据、金额、库存、订单状态和事务一致性。传统页面与 AI Tool 共用同一套 Service，确保两种交互方式执行一致的业务规则。

## 核心功能

| 模块 | 用户能力 | 后端实现 |
| --- | --- | --- |
| 用户与权限 | 注册、登录和保持登录状态 | BCrypt 密码哈希、JWT 认证、服务端用户上下文 |
| 商品 | 浏览列表与详情，按关键词、分类和价格区间筛选 | MyBatis-Plus 查询、上下架状态与库存校验 |
| 购物车 | 查看、添加、修改数量、删除和清空，查看小计与总额 | 用户数据隔离、库存校验、用户级数据库锁 |
| 订单 | 购物车结算、订单列表、详情和待支付订单取消 | 服务器端计价、订单明细、幂等键和事务管理 |
| 支付 | 创建与查询支付单，执行模拟支付 | 支付状态机、金额校验、支付与取消状态竞争 |
| 库存 | 下单扣减、取消恢复 | 条件更新、事务回滚和重复恢复保护 |
| 物流 | 按订单查询物流位置、状态和更新时间 | 订单归属校验、物流记录与用户数据隔离 |

模拟支付用于演示完整交易状态流转。待支付订单可以取消并恢复一次库存；模拟支付成功后订单进入待发货状态，当前流程不包含退款。

## AI 智能购物

### 自然语言需求理解

用户可以直接输入：

- 帮我推荐 500 元以内的耳机。
- 推荐适合大学生使用的手机。
- 我想买一双适合跑步的鞋。
- 预算 1000 元，帮我搭配一套跑步装备。

模型提取预算、商品类别、使用场景和用户偏好，再调用商品查询或推荐 Tool 获取真实商品数据。

### 多轮对话与上下文记忆

用户可以在后续对话中继续补充“适合通勤”“续航更好”或“介绍第二款商品”等条件。后端使用 `userId:memoryId` 隔离会话，默认采用内存 ChatMemory，可选使用 MongoDB 持久化；前端本地会话同样按登录用户隔离。

### 商品推荐

推荐服务从 MySQL 可售商品中筛选候选，根据预算、商品类别、使用场景、品牌和功能偏好进行规则评分排序，返回商品 ID、价格、库存和推荐理由。商品价格与库存由后端实时查询，模型负责组织自然语言说明。

### 跑步装备组合规划

专项规划 Tool 根据总预算与跑鞋价格上限，查询在售跑鞋和服装，过滤缺货商品，计算组合总金额并返回满足约束的候选方案。规划结果由用户继续选择，可用于后续加购。

## Agent Tool Calling

LangChain4j 将 18 个业务方法注册为结构化 Tool。模型根据用户意图选择 Tool，Tool 从服务端上下文取得当前用户，再调用已有 Service。

| 分类 | Tool | 功能 |
| --- | --- | --- |
| 商品 | `searchProduct`、`getProductDetail`、`recommendProducts` | 搜索商品、查询详情、按条件推荐 |
| 知识与规划 | `searchKnowledgeBase`、`planRunningKit` | 商品知识检索、跑步装备组合规划 |
| 购物车 | `listMyCart`、`addToCart`、`updateCartQuantity`、`removeCartItem`、`clearMyCart` | 查看和管理当前用户购物车 |
| 订单 | `listMyOrders`、`getMyOrderDetail` | 查询当前用户订单与明细 |
| 物流与支付 | `getLogistics`、`listMyLogistics`、`getPaymentStatus` | 查询物流和模拟支付状态 |
| 交易确认 | `requestCheckoutConfirmation`、`requestCancelConfirmation`、`requestPaymentConfirmation` | 申请结算、取消订单和模拟支付确认 |

交易确认 Tool 负责创建确认挑战，实际执行由用户点击前端确认卡片后，通过独立 JWT 接口触发。

## 商品 RAG

```mermaid
flowchart LR
    P[(MySQL 可售商品)] --> TXT[标准化商品文本]
    TXT --> EMB[text-embedding-v3 / 1024 维]
    EMB --> IDX[内存索引或 MongoDB 持久化]
    Q[用户问题] --> QE[查询 Embedding]
    QE --> HY[余弦相似度 80% + 词法重合 20%]
    IDX --> HY
    HY --> TOP[Top-K / no-answer 门槛]
    TOP --> LLM[qwen4-max 组织回复]
```

RAG 处理流程：

1. 从 MySQL 读取真实可售商品。
2. 将名称、分类、价格、库存和描述组织为版本化文本。
3. 使用 `text-embedding-v3` 生成默认 1024 维向量。
4. 默认使用内存索引，可选使用 MongoDB 保存商品文本、metadata 与 embedding。
5. 对用户问题生成查询向量，融合余弦相似度与词法重合分数。
6. 按相关性返回 Top-K 商品知识片段，由 `qwen4-max` 组织回复。

索引记录 Embedding 模型、维度、配置版本和商品文本版本。商品新增、修改或上下架后，事务提交事件触发缓存与索引刷新。no-answer 门槛结合词法锚点和最高混合分数，用于拦截相关性不足的查询。

固定 20 题 Retriever 评估结果：

| 指标 | 结果 |
| --- | ---: |
| 有商品期望的问题 | 16 |
| Recall@1 | 0.5000 |
| Recall@3 | 0.5625 |
| Hit@3 | 0.6250 |
| 无答案问题 | 4 |

无答案准确率尚未单独计算，评估条件和问题集见 [RAG 评估说明](docs/rag-evaluation.md)。

## 交易安全设计

```mermaid
sequenceDiagram
    participant U as 用户
    participant V as Vue 确认卡片
    participant A as LangChain4j Agent
    participant C as 确认挑战服务
    participant X as 交易协调服务
    participant DB as MySQL

    U->>A: 提出结算、支付或取消需求
    A->>C: 申请确认挑战
    C->>DB: 保存 PENDING 挑战、快照指纹与 nonce 摘要
    C-->>V: 返回结构化确认信息
    V-->>U: 展示商品、数量、金额和操作内容
    U->>V: 点击确认
    V->>X: 独立 JWT 请求
    X->>DB: 锁 challenge → user → cart → product
    X->>X: 校验用户、会话、操作、有效期和快照
    X->>DB: 执行业务并保存 CONSUMED 结果
    X-->>V: 返回可重复查询的业务结果
```

### 一次性确认挑战

- 挑战有效期为 5 分钟，绑定用户、会话、操作、业务目标和金额。
- nonce 只在前端组件内存中短暂保存，数据库保存 SHA-256 摘要。
- `SELECT ... FOR UPDATE`、状态条件更新和唯一约束控制并发消费。
- 挑战状态包括 `PENDING`、`CONSUMED`、`REJECTED`、`EXPIRED` 和 `INVALIDATED`。
- 已成功执行的挑战保存业务结果引用，网络重试返回原结果。

### 服务器端交易快照

结算确认由后端生成不可变购物车快照，记录购物车 ID、商品 ID、名称、数量、规范化单价、小计和总额，并计算稳定的 SHA-256 指纹。执行时重新锁定并读取购物车、商品价格、状态和库存；数据发生变化时使旧挑战失效。

## 系统架构

系统采用前后端分离的模块化单体架构。Vue 前端通过 REST API 访问 Spring Boot；传统页面和 AI Tool 复用业务 Service。MySQL 保存业务事实，Redis、MongoDB 与 RabbitMQ 按运行场景选择启用。

```mermaid
flowchart TB
    subgraph Browser[浏览器]
        Vue[Vue 3 / Element Plus]
        Safe[JWT、用户级会话、DOMPurify]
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
        Mongo[(MongoDB 7 可选记忆与向量)]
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

## 技术实现

- **事务与并发**：订单、明细、支付单、物流、库存、购物车与挑战在 Spring 事务中协作；统一锁顺序为 `challenge → user → cart → product → order/payment/logistics/outbox`。
- **幂等处理**：checkout 使用幂等键；确认挑战一次消费；支付和取消通过状态条件更新竞争；库存扣减与恢复采用数据库条件更新。
- **Redis Cache-Aside**：商品读取使用缓存；商品更新后切换版本命名空间完成 O(1) 失效；缓存异常时回退 MySQL。
- **Transactional Outbox**：订单事务同时写入 Outbox；启用 RabbitMQ 后异步发布订单审计事件，消费者通过数据库记录去重。
- **权限与前端安全**：JWT 建立用户上下文，Service 校验资源归属；DOMPurify 清洗模型 Markdown；模型凭据只保存在后端。
- **会话与向量持久化**：ChatMemory 和商品向量默认使用内存，可分别选择 MongoDB 持久化。
- **可观测性**：traceId 贯穿请求；Tool 审计记录名称、耗时、成功状态和脱敏摘要；Actuator 暴露 health、info、metrics 与 prometheus 端点。
- **数据库演进**：Flyway V1-V9 管理表结构，覆盖用户、支付、消息幂等、Tool 审计、checkout 幂等、Outbox、确认挑战和商品目录质量约束。

## 技术栈

| 分组 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.2.6、Spring MVC、Spring Security、MyBatis-Plus 3.5.11、Maven |
| 认证 | JJWT 0.12.6、BCrypt、资源归属校验 |
| 前端 | Vue 3.5、Vite 5.3、Vue Router 4、Element Plus 2.7、Axios、marked、DOMPurify |
| AI 应用 | LangChain4j 1.0.0-beta3、qwen4-max、text-embedding-v3、Tool Calling、ChatMemory、RAG |
| 数据 | MySQL 8.x；Redis 7、MongoDB 7 为可选组件 |
| 消息与工程 | RabbitMQ 3.13（可选）、Transactional Outbox、Flyway、Actuator、Prometheus、Grafana、JUnit 5 |
| 容器 | Temurin 21、Maven 3.9.9、Node 20、Nginx 1.27 |

## 项目运行截图

以下页面使用隔离测试账号和合成数据运行。

### 商品列表与筛选

![商品列表](docs/images/商品列表.png)

### AI 查询商品

模型通过商品 Tool 查询数据库中的商品名称、价格和库存。

![AI 商品查询](docs/images/AI商品查询.png)

### 多轮预算推荐

后续对话沿用前一轮商品上下文和预算条件。

![AI 多轮推荐](docs/images/AI多轮推荐.png)

### AI 操作购物车

模型调用购物车 Tool 加入商品，页面显示数量、单价和合计金额。

![AI 智能购物车](docs/images/AI智能购物车.png)

### 交易确认卡片

后端生成结构化交易信息，用户在卡片中核对商品和金额后决定是否执行。

![AI 交易确认卡片](docs/images/AI交易确认卡片.png)

### 我的订单

![我的订单](docs/images/我的订单.png)

### 物流查询

![物流查询](docs/images/物流查询.png)

登录注册、商品组合筛选、预算场景推荐、多轮需求调整、跑步装备规划、AI 修改/删除购物车、结算、模拟支付、取消订单、AI 物流查询与 Tool 调用审计等运行页面见 [功能说明](docs/功能说明.md#12-功能页面与运行证据) 和 [完整截图清单](docs/images/README.md)。

## 项目结构

```text
.
├── frontend/                         # Vue 3 前端
│   └── src/
│       ├── api/                      # REST API 封装
│       ├── layout/                   # 主布局与导航
│       ├── router/                   # 路由与登录保护
│       ├── store/                    # 用户与会话状态
│       └── views/                    # 商品、购物车、订单、物流、AI 页面
├── src/main/java/com/example/aixiaogou/
│   ├── ai/                           # AI Service、Tools、Retriever、Memory
│   ├── controller/                   # REST 与交易确认接口
│   ├── service/                      # 业务、快照、挑战与协调 Service
│   ├── mapper/                       # MyBatis-Plus Mapper 与锁定 SQL
│   └── observability/                # traceId、指标与 Tool 审计
├── src/main/resources/
│   ├── db/migration/                 # Flyway V1-V9
│   ├── prompts/                      # AI Prompt
│   └── application.yml               # 环境变量映射与运行配置
├── monitoring/                       # Prometheus 与 Grafana 配置
├── docs/                             # 功能、架构、安全、运行与评估文档
├── docker-compose.yml
├── .env.example
└── pom.xml
```

## 快速开始

### 环境要求

- JDK 21+、Maven 3.9+
- Node.js 18+（容器构建使用 Node 20）
- MySQL 8.x
- AI 功能需要可用的阿里云百炼 API Key
- Redis、MongoDB、RabbitMQ 为可选组件

### 1. 配置环境

复制 `.env.example` 为根目录 `.env`，填写本机数据库、JWT 和百炼配置。`.env` 已加入 Git 忽略列表，前端不读取模型 Key。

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

新数据库设置 `FLYWAY_ENABLED=true` 后，由应用执行 `src/main/resources/db/migration/`。

```bash
# 后端
mvn spring-boot:run

# 前端
cd frontend
npm install
npm run dev
```

- 前端：`http://localhost:5173`
- 后端：`http://localhost:8080`
- 健康检查：`http://localhost:8080/actuator/health`

完整配置和 Docker Compose 说明见 [运行说明](docs/运行说明.md)。

## 测试与验证

| 验证项 | 结果 |
| --- | --- |
| Maven 默认测试套件 | 118 项：95 通过、0 失败、23 项按外部环境条件跳过 |
| 订单、支付、库存真实 MySQL 并发测试 | 6 / 6 通过 |
| 确认挑战真实 MySQL 并发测试 | 10 / 10 通过 |
| qwen4-max、Embedding、RAG、Redis、MongoDB 外部集成 | 7 / 7 通过 |
| 前端用户级聊天存储隔离测试 | 1 / 1 通过 |
| 前端生产构建 | 1686 个模块构建成功 |
| 浏览器登录、推荐、购物车与确认卡片 | 联调通过 |
| 隔离环境结算、模拟支付、库存与物流 | 完整链路通过 |

默认测试套件中的 23 项需要显式指定隔离 MySQL 数据库或真实外部服务。常用验证命令：

```bash
mvn test
cd frontend
npm test
npm run build
```

## 相关文档

- [功能说明](docs/功能说明.md)
- [技术架构说明](docs/技术架构说明.md)
- [运行说明](docs/运行说明.md)
- [AI Tool 安全说明](docs/ai-tool-safety.md)
- [RAG 评估说明](docs/rag-evaluation.md)
- [项目截图说明](docs/images/README.md)
