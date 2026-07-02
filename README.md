# Multi-Agent E-Commerce Recommendation System

基于 Java 17 + Spring Boot 3.4 的多 Agent 电商推荐后端。项目不是单纯的 LLM 调用 demo，而是围绕推荐业务链路补齐了 Agent 编排、Tool Calling、Planner/RAG、MCP 工具接入、记忆、评测、审计、可观测性和生产配置校验。

核心链路：

```text
Recommend -> Agent Trace -> History -> Feedback -> Memory -> Evaluation
```

## 当前能力概览

- 固定多 Agent 推荐链路：Intent、User Profile、Product Recall/Rerank、Inventory、Marketing Copy、Critic。
- Agentic Tool Calling：LLM 可选择调用本地工具和 MCP 工具。
- Planner / Router：按意图路由到推荐、对比、优惠查询、RAG 问答、售后支持等流程。
- RAG：支持知识切分、ingestion、混合检索、pgvector、真实 embedding、reranking、faithfulness guard。
- MCP：支持本地 demo 工具、remote gateway、stdio MCP client、多 server discovery、工具权限、审计、输出清洗。
- Memory：用户偏好记忆、事件记忆、任务记忆、异步总结能力和 memory evaluation。
- Harness：支持 agent workflow run、replay、trajectory、tool traces 和 harness evaluation。
- Observability：requestId/traceId、operation span、tool audit、Micrometer metrics、Prometheus、readiness report。
- Security：API key、admin endpoint、角色、rate limit、prompt injection guard、生产配置 fail-fast。
- Engineering：Flyway、Docker、Compose、GitHub Actions、Testcontainers、单元/集成测试。

## 技术栈

- Java 17
- Spring Boot 3.4
- Spring MVC
- Spring Data JPA
- Flyway
- H2 / PostgreSQL + pgvector
- Spring AI OpenAI starter
- Micrometer + Actuator + Prometheus
- Springdoc OpenAPI / Swagger UI
- JUnit 5 / MockMvc / Testcontainers
- Docker / Docker Compose
- Maven Wrapper

## 目录结构

```text
src/main/java/com/ecommerce
├── agent          # 固定工作流中的专职 Agent
├── common         # tracing、安全、限流等通用组件
├── config         # OpenAPI、生产配置校验等配置
├── controller     # REST API
├── entity         # JPA entity
├── exception      # 全局异常处理
├── model          # DTO / View / Request / Response
├── orchestrator   # Supervisor 编排器
├── repository     # Spring Data Repository
└── service        # RAG、MCP、Memory、Harness、Evaluation 等核心服务
```

## 架构图

```mermaid
flowchart TD
    Client["Client / API Consumer"] --> Controller["RecommendationController"]
    Controller --> Security["Security / RateLimit / PromptGuard"]
    Security --> Orchestrator["SupervisorOrchestrator"]

    Orchestrator --> Intent["IntentAgent"]
    Orchestrator --> Profile["UserProfileAgent"]
    Orchestrator --> Recall["ProductRecAgent"]
    Orchestrator --> Inventory["InventoryAgent"]
    Orchestrator --> Copy["MarketingCopyAgent"]
    Orchestrator --> Critic["CriticAgent"]

    Controller --> Agentic["AgenticRecommendationService"]
    Agentic --> Toolset["RecommendationToolset"]
    Toolset --> LocalTools["Local Agent Tools"]
    Toolset --> Mcp["MCP Tool Executor"]

    Controller --> Planner["PlannerRouterService"]
    Planner --> Rag["KnowledgeRagService"]
    Rag --> Retriever["Hybrid Retriever"]
    Retriever --> VectorStore["Memory / pgvector Store"]
    Rag --> Rerank["Cross Encoder Rerank"]

    Controller --> Memory["UserMemoryService"]
    Controller --> Harness["AgentRunHarness"]
    Controller --> Eval["Evaluation Services"]

    Orchestrator --> History["RecommendationHistoryService"]
    Toolset --> Audit["ToolAuditService"]
    Controller --> Obs["ObservabilityService"]
    Obs --> Metrics["Actuator / Prometheus"]
    Obs --> OpTrace["OperationTraceService"]
```

## Profile 说明

| Profile | 用途 | 数据库 | 说明 |
|---|---|---|---|
| `dev` | 本地开发 | H2 | 默认 profile，适合快速启动和演示 |
| `test` | 测试 | H2/Testcontainers | Maven 测试使用 |
| `pgvector` | 真实向量库 | PostgreSQL + pgvector | 使用 PostgreSQL Flyway migration |
| `prod` | 生产约束 | PostgreSQL + pgvector | 开启生产配置 fail-fast |

生产建议使用：

```text
SPRING_PROFILES_ACTIVE=prod,pgvector
```

## 本地启动

### 1. 使用 Maven Wrapper

Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

Linux / macOS:

```bash
./mvnw spring-boot:run
```

默认使用 `dev` profile，可在不配置真实 LLM key 的情况下运行 mock/rule-based 流程。

### 2. 访问地址

- API base URL: `http://localhost:8080/api/v1`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Actuator Health: `http://localhost:8080/actuator/health`
- Prometheus Metrics: `http://localhost:8080/actuator/prometheus`

## 测试

```powershell
.\mvnw.cmd test
```

当前测试覆盖方向：

- Agent 单测
- Controller MockMvc 测试
- Planner / Router 测试
- RAG ingestion / reranking 测试
- MCP stdio integration 测试
- Memory / Feedback 服务测试
- Harness / Evaluation 测试
- Operation trace / tool audit 降级测试
- Production config validator 测试
- PostgreSQL Flyway migration integration test

## Docker / Compose

项目提供 `compose.yml`，默认按生产方式启动：`prod,pgvector`。

启动前需要设置必要环境变量：

```powershell
$env:DB_PASSWORD="change-me"
$env:ECOM_API_KEYS="local-admin-key"
$env:ECOM_LLM_API_KEY="your-llm-key"
$env:ECOM_RAG_EMBEDDING_API_KEY="your-embedding-key"
$env:ECOM_MCP_GATEWAY_URL="http://your-mcp-gateway:8081"
docker compose up --build
```

如果要同时启动 Prometheus 和 Grafana：

```powershell
docker compose -f compose.yml -f compose.observability.yml up --build
```

默认入口：

- Prometheus: `http://localhost:9090`
- Grafana: `http://localhost:3000`
- Grafana dashboard: `Multi-Agent E-Commerce Observability`

如果使用 MCP stdio，而不是 gateway：

```powershell
$env:ECOM_MCP_STDIO_ENABLED="true"
$env:ECOM_MCP_STDIO_COMMAND="your-mcp-server-command"
```

生产配置校验会阻止以下情况启动：

- LLM 仍在 mock mode
- 未启用 API key security
- 未配置 API key
- 未启用 rate limit
- RAG 使用内存向量库
- embedding 使用 local provider
- embedding fallback 开启
- MCP 启用但没有配置 gateway 或 stdio command

如果只是临时验证镜像，可显式关闭生产校验：

```powershell
$env:ECOM_ENFORCE_PROD_READINESS="false"
```

## 核心 API

### 健康检查

```http
GET /api/v1/health
```

### 固定多 Agent 推荐

```http
POST /api/v1/recommend
Content-Type: application/json

{
  "userId": "user-1001",
  "scene": "homepage",
  "numItems": 3,
  "queryText": "推荐 3 个适合记笔记的平板"
}
```

### Agentic Tool Calling 推荐

```http
POST /api/v1/agentic/recommend
Content-Type: application/json

{
  "userId": "user-1001",
  "queryText": "我想买一台适合学习和记笔记的平板，预算 4000 左右"
}
```

### Planner 路由

```http
POST /api/v1/planner/route
Content-Type: application/json

{
  "userId": "user-1001",
  "queryText": "帮我对比 iPad Mini A17 和 iPad Air M3"
}
```

### RAG 查询

```http
POST /api/v1/rag/query
Content-Type: application/json

{
  "queryText": "平板买 8GB 还是 12GB 内存？",
  "topK": 3
}
```

### RAG 文档写入

```http
POST /api/v1/rag/documents
Content-Type: application/json

{
  "sourceId": "guide-tablet-memory-2026",
  "sourceType": "buying_guide",
  "title": "Tablet memory buying guide",
  "content": "...",
  "tags": ["tablet", "memory"]
}
```

### 删除 RAG 文档

```http
DELETE /api/v1/rag/documents/{sourceId}
```

### 推荐历史

```http
GET /api/v1/recommendations/{requestId}
```

### Agent 执行 trace

```http
GET /api/v1/recommendations/{requestId}/traces
```

### 用户记忆

```http
GET /api/v1/users/{userId}/memory
POST /api/v1/users/{userId}/memory/search
DELETE /api/v1/users/{userId}/memory
```

Memory 当前包含 profile memory、preference facts、event memory、task memory、异步 recent behavior summary、task continuity reflection。搜索接口会在 facts/events/tasks 上做统一排序：有 embedding provider 时使用语义相似度，同时结合关键词命中、importance/confidence 和时间衰减；没有 embedding provider 时退回关键词 + 重要性 + 新鲜度。

### 任务记忆

```http
POST /api/v1/users/{userId}/memory/tasks
GET  /api/v1/users/{userId}/memory/tasks
```

### 用户反馈

```http
POST /api/v1/feedback
Content-Type: application/json

{
  "userId": "user-1001",
  "requestId": "your-request-id",
  "productId": "P011",
  "feedbackType": "like"
}
```

`feedbackType` 支持：`click`、`like`、`dislike`。

## MCP 工具能力

### 查询可用工具

```http
GET /api/v1/agent-tools
GET /api/v1/mcp/tools
```

### MCP 健康状态

```http
GET /api/v1/mcp/health
```

### 调用 MCP 工具

```http
POST /api/v1/mcp/tools/{toolName}/call
Content-Type: application/json
X-User-Id: user-1001
X-User-Role: admin
X-Tenant-Id: tenant-a
X-Tool-Scopes: order:read,inventory:read

{
  "arguments": {
    "orderId": "ORDER-001",
    "userId": "user-1001"
  }
}
```

当前内置 demo MCP tools：

- `mcp_order_lookup`
- `mcp_inventory_query`
- `mcp_promotion_query`
- `mcp_customer_ticket`
- `mcp_web_search`

生产环境不建议使用 demo fallback。应配置：

- `ECOM_MCP_GATEWAY_URL`
- 或 `ECOM_MCP_STDIO_ENABLED=true` + `ECOM_MCP_STDIO_COMMAND`

## Harness / Evaluation

### 运行 harness

```http
POST /api/v1/harness/run
Content-Type: application/json

{
  "userId": "user-1001",
  "queryText": "recommend a tablet for study",
  "workflow": "planner"
}
```

### 查询 / 回放 harness

```http
GET  /api/v1/harness/runs
GET  /api/v1/harness/runs/{runId}
POST /api/v1/harness/replay/{runId}
```

### 评测接口

```http
POST /api/v1/evaluation/agent?quick=true
POST /api/v1/rag/evaluate
POST /api/v1/memory/evaluate
POST /api/v1/harness/evaluate
```

## Observability

### 观测摘要

```http
GET /api/v1/observability/summary
```

返回内容包括：

- service/version
- security/rate limit 状态
- tool policy
- recent tool audits
- metrics endpoint
- operation trace endpoint
- readiness endpoint

### 部署 readiness

```http
GET /api/v1/observability/readiness
```

用于检查当前运行配置是否仍处于 demo/mock 状态。

### Operation traces

```http
GET /api/v1/operation-traces
GET /api/v1/operation-traces/{traceId}
```

当前会记录：

- HTTP request span
- RAG query span
- MCP tool execution span

同时暴露 Micrometer 指标：

- `ecommerce.operation.spans`
- `ecommerce.operation.latency`
- `ecommerce.tool.calls`
- `ecommerce.tool.latency`
- `ecommerce.harness.runs`
- `ecommerce.harness.latency`
- `ecommerce.evaluation.score`
- `ecommerce.evaluation.latency`

### Prometheus / Grafana

监控配置位于：

- `monitoring/prometheus.yml`
- `monitoring/alert-rules.yml`
- `monitoring/grafana/provisioning/datasources/prometheus.yml`
- `monitoring/grafana/provisioning/dashboards/dashboards.yml`
- `monitoring/grafana/dashboards/multi-agent-ecommerce.json`

Prometheus 会抓取 `/actuator/prometheus`，Grafana 会自动 provision Prometheus datasource 和 `Multi-Agent E-Commerce Observability` dashboard。

当前 alert 覆盖：

- 应用不可达
- tool 调用错误率过高
- operation span 错误率过高
- MCP/tool p95 延迟过高
- operation p95 延迟过高
- evaluation score 低于阈值

### Tool audit

```http
GET /api/v1/tool-audits
```

审计写入采用降级策略：先写内存缓冲，再尝试落库。数据库异常不会反向影响工具主流程。

## 安全设计

### API Key

请求头：

```http
X-API-Key: your-api-key
X-User-Id: user-1001
X-User-Role: admin
X-Tenant-Id: tenant-a
```

默认公开路径：

- `/api/v1/health`
- `/actuator/health`
- `/swagger-ui`
- `/webjars`
- `/v3/api-docs`

默认 admin 路径：

- `/api/v1/tool-audits`
- `/api/v1/observability`
- `/api/v1/operation-traces`
- `/api/v1/mcp/health`
- `/actuator`

### Tool policy

配置项：

```yaml
app:
  tool-policy:
    allowed-tools: "*"
    denied-tools: ""
    admin-roles: "admin"
    role-policies: "user:mcp_inventory_query|mcp_promotion_query|mcp_web_search;support:mcp_order_lookup|mcp_customer_ticket|mcp_inventory_query|mcp_promotion_query|mcp_web_search;admin:*"
```

### Prompt injection 防护

项目在以下位置做了基础防护：

- 用户输入进入推荐 / planner / RAG / harness 前
- RAG 文档 ingestion 前
- MCP 工具输出进入 agent 上下文前

## 数据库与迁移

普通 H2/dev migration：

```text
src/main/resources/db/migration
```

PostgreSQL/pgvector migration：

```text
src/main/resources/db/postgresql/migration
```

主要持久化表：

- `recommendation_request_record`
- `recommendation_item_record`
- `agent_execution_trace_record`
- `user_memory_record`
- `user_feedback_record`
- `user_memory_event_record`
- `user_preference_fact_record`
- `user_task_memory_record`
- `harness_run_record`
- `tool_audit_record`
- `operation_trace_record`
- `rag_knowledge_chunk`

## 生产环境关键配置

最小生产配置示例：

```text
SPRING_PROFILES_ACTIVE=prod,pgvector
DB_URL=jdbc:postgresql://postgres:5432/multi_agent_ecommerce
DB_USERNAME=ecommerce
DB_PASSWORD=change-me
ECOM_API_KEYS=prod-api-key
ECOM_LLM_API_KEY=your-llm-key
ECOM_RAG_EMBEDDING_API_KEY=your-embedding-key
ECOM_RAG_EMBEDDING_PROVIDER=openai
ECOM_RAG_EMBEDDING_FALLBACK_ENABLED=false
ECOM_SECURITY_ENABLED=true
ECOM_RATE_LIMIT_ENABLED=true
ECOM_MCP_GATEWAY_URL=http://mcp-gateway:8081
```

如果生产配置不满足约束，`ProductionConfigValidator` 会在应用启动时直接失败。

## CI

GitHub Actions 文件：

```text
.github/workflows/ci.yml
```

当前 CI 执行：

- JDK 17 setup
- Maven test
- ProductionConfigValidator guardrail test
- PostgreSQL / pgvector Flyway migration integration test
- Docker Compose config validation
- Docker image build

## 面试 / 项目讲解建议

建议按这条线讲：

1. 固定多 Agent 推荐链路解决稳定业务编排问题。
2. Agentic Tool Calling 解决动态工具选择问题。
3. Planner / Router 解决多任务入口路由问题。
4. RAG + pgvector + reranking 解决知识增强和可解释推荐问题。
5. Memory + Feedback 形成用户偏好闭环。
6. Harness / Evaluation 让 Agent 系统可回放、可评估。
7. Tool permission / audit / prompt injection guard 解决安全边界问题。
8. traceId / operation trace / metrics / readiness / prod validator 解决工程化上线问题。

## 当前仍可继续增强的方向

这些不是当前运行必须项，属于进一步生产化增强：

- 使用 Spring Security / OAuth2 Resource Server 替代轻量 API key filter。
- 接入 OpenTelemetry，将 request trace、operation span、MCP/RAG/tool span 输出到标准 tracing backend。
- 将 harness / RAG / memory evaluation 做成 CI quality gate，低于阈值时阻断合并。
- 增加更真实的 remote cross-encoder provider integration test。
- 增加 secret manager / externalized config 示例，减少环境变量散落。
