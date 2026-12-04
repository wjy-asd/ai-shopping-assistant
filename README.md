# AI 小购｜电商智能购物助手

AI 小购是一个面向电商场景的全栈 AI 应用实践项目。项目使用 Spring Boot 与 Vue 3 实现商品、购物车、订单和物流等基础业务，并通过 LangChain4j 接入阿里云百炼 `qwen4-max`、Tool Calling、会话记忆和商品 RAG，让用户可以用自然语言查询商品、获取推荐和查看自己的业务数据。

项目的重点不是把普通接口包装成聊天窗口，而是验证一套可落地的 AI 业务边界：查询类工具复用现有 Service，高风险交易必须经过独立的用户确认流程，模型不能自行获得执行授权。

## 核心能力

- 商品浏览、关键字与分类筛选、价格区间查询
- 登录用户的购物车、订单和物流管理
- `qwen4-max` 中文多轮对话与 LangChain4j Tool Calling
- `text-embedding-v3` 商品向量化、词法与向量融合检索、Top-K 推荐
- 按 `userId:memoryId` 隔离的会话记忆，可选 MongoDB 持久化
- MySQL 业务数据、Redis Cache-Aside、可选 MongoDB 向量存储
- AI 交易确认卡片：挑战、快照、一次消费、幂等结果与并发保护
- 订单、支付、库存状态竞争与事务回滚保护
- Transactional Outbox 与可选 RabbitMQ 非核心审计链路
- JWT、资源归属校验、敏感日志控制和模型凭据后端隔离

## 真实运行截图

以下截图来自本地真实前后端、真实 `qwen4-max` 调用和隔离 MySQL 测试库。截图数据均为合成测试数据，不包含真实用户资料或生产密钥。

### AI 商品工具查询

模型通过只读 Tool 查询商品详情，回复中的名称、价格和库存来自隔离数据库。

![AI 商品工具查询](docs/images/AI商品查询.png)

### 多轮智能推荐

第二轮对话保留上一轮商品上下文，在预算限制内给出数量建议，没有修改购物车或订单。

![AI 多轮推荐](docs/images/AI多轮推荐.png)

### AI 智能购物车

模型通过真实 Tool Calling 将合成测试商品加入当前用户购物车，页面展示数据库中的数量、单价和合计金额。

![AI 智能购物车](docs/images/AI智能购物车.png)

### AI 交易确认卡片

模型只能申请后端确认挑战；前端根据结构化元数据展示商品和金额，用户点击“确认执行”前不会创建订单或扣减库存。

![AI 交易确认卡片](docs/images/AI交易确认卡片.png)

### 商品列表

![商品列表](docs/images/商品列表.png)

### 我的订单

![我的订单](docs/images/我的订单.png)

### 物流查询

![物流查询](docs/images/物流查询.png)

商品查询、推荐、购物车和确认卡片均来自真实前后端与真实模型调用。购物车与确认卡片使用可销毁的专属临时数据库；截图时未点击最终确认，未创建订单、支付或物流记录，也未扣减库存。

## 系统架构

```mermaid
flowchart LR
    U[用户] --> V[Vue 3 / Element Plus]
    V --> A[Spring Boot REST API]
    A --> S[Spring Security / JWT]
    A --> B[商品、购物车、订单、物流 Service]
    B --> M[(MySQL)]
    B --> R[(Redis)]

    A --> L[LangChain4j AI Service]
    L --> Q[qwen4-max]
    L --> T[受控业务 Tools]
    T --> B
    L --> C[ChatMemory]
    C --> G[(内存 / MongoDB)]

    B --> E[text-embedding-v3]
    E --> H[混合检索与 Top-K]
    H --> L

    B --> O[Transactional Outbox]
    O -. 可选 .-> MQ[RabbitMQ]
```

更完整的调用链、数据边界与事务设计见 [技术架构说明](docs/技术架构说明.md)。

## AI 业务安全边界

查询商品、购物车、订单和物流的 Tool 只调用经过权限校验的业务 Service。结算、取消待支付订单和模拟支付不作为可被模型直接执行的 Tool 暴露，而是采用以下流程：

```text
模型申请确认挑战
    → 后端生成结构化确认元数据和服务器端交易快照
    → 前端展示确认卡片
    → 用户点击确认
    → 独立 JWT HTTP 请求执行
    → MySQL 事务校验挑战、用户、会话、快照和状态
```

- 挑战与用户、会话、操作和业务目标绑定，并设有有效期。
- nonce 仅在前端组件内存中保存，数据库只保存 SHA-256 摘要。
- `SELECT ... FOR UPDATE` 与条件更新保证挑战只能被成功消费一次。
- 购物车变化、价格变化、库存不足或身份不匹配都会使旧确认失效。
- 网络重试可返回已保存的业务结果，不会重复创建订单。
- 待发货表示模拟支付已成功；当前没有退款流程，因此只允许取消待支付订单。

详细说明见 [功能说明](docs/功能说明.md)。

## 商品 RAG

商品检索以 MySQL 中的可售商品为事实来源：

1. 使用 `text-embedding-v3` 生成 1024 维向量。
2. 在内存或 MongoDB 中维护带版本元数据的商品向量。
3. 融合向量相似度与轻量词法匹配。
4. 应用价格、分类、库存和可售状态过滤。
5. 按 Top-K 返回候选；低于 no-answer 阈值时拒绝编造推荐。
6. 商品新增、修改或状态变化后只刷新受影响向量。

当前方案是适合中小型商品目录的轻量实现，向量检索仍在 Java 层完成，并未声称使用独立向量数据库。

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.2.6、Spring MVC、Spring Security、MyBatis-Plus 3.5.11 |
| AI | LangChain4j 1.0.0-beta3、qwen4-max、text-embedding-v3、Tool Calling、ChatMemory、RAG |
| 数据 | MySQL、Redis、MongoDB（可选记忆和向量持久化）、RabbitMQ（可选） |
| 前端 | Vue 3、Vite 5、Vue Router、Element Plus、Axios、marked、DOMPurify |
| 工程 | Flyway、Docker Compose、Actuator、Prometheus、Grafana、JUnit 5 |

## 项目结构

```text
.
├── frontend/                         # Vue 3 前端
│   └── src/
│       ├── api/                      # REST API 封装
│       ├── router/                   # 路由与登录保护
│       ├── store/                    # 用户与分会话消息状态
│       └── views/                    # 商品、购物车、订单、物流、AI 客服
├── src/main/java/com/example/aixiaogou/
│   ├── ai/                           # AI Service、Tools、Retriever、Memory
│   ├── controller/                   # REST 与独立确认接口
│   ├── service/                      # 业务、快照、挑战与协调 Service
│   ├── mapper/                       # MyBatis-Plus Mapper
│   └── entity/                       # 业务实体
├── src/main/resources/
│   ├── application.yml               # 环境变量映射与运行配置
│   ├── db/migration/                 # Flyway 迁移
│   ├── prompts/                      # AI Prompt
│   └── sql/init.sql                  # 兼容初始化脚本
├── docs/                             # 功能、架构与运行文档
├── docker-compose.yml
├── .env.example
└── pom.xml
```

## 快速开始

### 环境要求

- JDK 21+
- Maven 3.9+
- Node.js 18+
- MySQL 8.x
- 可选：Redis、MongoDB、RabbitMQ
- 需要 AI 功能时：可用的阿里云百炼 API Key

### 1. 配置本地环境

复制 `.env.example` 为项目根目录 `.env`，填写本机配置。Spring Boot 通过 `spring.config.import=optional:file:.env[.properties]` 读取该文件。

```properties
MYSQL_URL=jdbc:mysql://localhost:3306/ai_xiaogou?serverTimezone=Asia/Shanghai
MYSQL_USERNAME=root
MYSQL_PASSWORD=change-me
DASHSCOPE_API_KEY=replace-with-your-dashscope-api-key
JWT_SECRET=replace-with-at-least-32-random-characters
AI_MEMORY_STORE=in-memory
RAG_VECTOR_STORE=in-memory
MQ_ENABLED=false
```

`.env` 已被 Git 忽略；仓库只保留不含真实凭据的 `.env.example`。前端不读取百炼 API Key。

### 2. 初始化数据库

新环境优先启用 Flyway：

```properties
FLYWAY_ENABLED=true
```

兼容旧开发库时也可以手动执行 `src/main/resources/sql/init.sql`，但不要同时对同一个未知数据库盲目重复初始化。

### 3. 启动后端

```bash
mvn spring-boot:run
```

后端默认地址为 `http://localhost:8080`，健康检查为 `http://localhost:8080/actuator/health`。

### 4. 启动前端

```bash
cd frontend
npm install
npm run dev
```

前端默认地址为 `http://localhost:5173`。完整配置、Docker Compose 和验证命令见 [运行说明](docs/运行说明.md)。

## 测试与验收

最终权威回归记录：

| 验证项 | 结果 |
| --- | --- |
| Maven 默认测试套件 | 118 项：95 通过、0 失败、23 项真实服务测试按开关跳过 |
| 订单、支付、库存真实 MySQL 并发测试 | 6 / 6 通过 |
| 确认挑战真实 MySQL 并发测试 | 10 / 10 通过 |
| 真实 qwen4-max、Embedding、RAG、Redis、MongoDB 集成测试 | 7 / 7 通过 |
| 前端用户级聊天存储隔离测试 | 1 / 1 通过 |
| 前端生产构建 | 1686 个模块构建成功 |
| 浏览器端登录、推荐、购物车与确认卡片联调 | 通过 |
| 隔离环境完整结算、模拟支付、库存与物流链路 | 通过 |

常用命令：

```bash
mvn test
cd frontend
npm test
npm run build
```

真实模型和外部服务测试需要显式满足对应环境条件；普通单元测试不会被包装成“真实集成测试”。

## 当前边界

- 支付是项目内的模拟状态机，不连接真实支付平台，也没有退款流程。
- 当前为模块化单体，不是微服务系统；RabbitMQ 只承担可选的非核心审计事件。
- RAG 使用内存或 MongoDB 保存向量，由 Java 完成相似度与词法融合检索。
- 前端聊天为非流式响应。
- 商品模型当前没有图片字段，截图不伪造商品图片。
- 账号体系未包含验证码、找回密码和生产级风控。
- Flyway 9.22.3 在 MySQL 8.4 下会提示版本验证警告，已验证迁移可执行，但尚未升级依赖。
- 仓库当前未声明开源 License；公开可见不等同于授予复用许可。

## 文档

- [功能说明](docs/功能说明.md)
- [技术架构说明](docs/技术架构说明.md)
- [运行说明](docs/运行说明.md)
- [AI Tool 安全说明](docs/ai-tool-safety.md)
- [RAG 评估说明](docs/rag-evaluation.md)
