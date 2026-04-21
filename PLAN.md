# LCM POC - AutoContextMemory 实现计划

## 概述
基于 AgentScope 的 `AutoContextMemory` 实现一个 LCM（Lossless Context Management）的 POC，提供多轮聊天 API 和上下文查看 API，使用 JSON 文件持久化会话。

## 1. 添加依赖

**文件**: `backend/build.gradle`

```groovy
implementation "io.agentscope:agentscope:1.0.10"
```

## 2. 配置文件

**文件**: `backend/src/main/resources/application.yml`

```yaml
server:
  port: 8080

spring:
  application:
    name: backend

agentscope:
  model:
    provider: openai          # openai / dashscope
    api-key: ${OPENAI_API_KEY}
    model-name: gpt-4o
    base-url:                 # 可选，自定义 base-url
  memory:
    msg-threshold: 10         # 低阈值便于 POC 演示压缩效果
    last-keep: 4
    token-ratio: 0.3
    max-token: 4096
  session:
    dir: ./sessions           # JSON 文件存储目录
```

## 3. 文件结构

```
backend/src/main/java/com/lossless/backend/
├── BackendApplication.java
├── config/
│   └── AgentScopeConfig.java       # 读取配置，创建 Model 实例
├── controller/
│   └── ChatController.java         # REST API 入口
├── service/
│   ├── ChatService.java            # 聊天逻辑 + 会话管理
│   └── SessionManager.java         # JSON 文件持久化
└── dto/
    ├── ChatRequest.java            # POST /api/chat 请求体
    ├── ChatResponse.java           # 聊天响应
    ├── SessionResponse.java        # 会话列表响应
    └── ContextViewResponse.java    # 上下文查看响应
```

## 4. API 设计

### POST `/api/sessions`
创建新会话，返回 sessionId。

### GET `/api/sessions`
列出所有会话。

### DELETE `/api/sessions/{sessionId}`
删除会话。

### POST `/api/chat`
多轮聊天接口。
- 请求: `{ "sessionId": "xxx", "message": "用户消息" }`
- 响应: `{ "reply": "AI 回复", "messageCount": 5, "compressed": true }`

### GET `/api/context/{sessionId}`
查看会话的上下文状态，返回：
- `workingMemory`: 工作存储（压缩后的消息，即 LLM 实际看到的内容）
- `originalMemory`: 原始存储（完整历史）
- `compressionEvents`: 压缩事件列表（策略类型、时间、token 节省等）
- `offloadContext`: 被 offload 的内容（UUID -> 原始消息）

### POST `/api/context/{sessionId}/compress`
手动触发压缩（可选，方便测试）。

## 5. 核心实现

### AgentScopeConfig.java
- 读取 `agentscope.*` 配置
- 根据 provider 创建 `OpenAIChatModel` 或 `DashScopeChatModel`
- 创建 `AutoContextConfig`
- 将 Model 和 Config 注册为 Spring Bean

### ChatService.java
- 维护 `ConcurrentHashMap<String, AutoContextMemory>` 管理每个 session 的内存
- 同时维护每个 session 对应的 `ReActAgent` 实例
- 聊天时：构建 `Msg` -> `agent.call(msg).block()` -> 返回回复文本
- 每次聊天后，将 session 状态保存到 JSON 文件

### SessionManager.java (JSON 持久化)
- 使用 AgentScope 自带的 `SessionManager` + `JsonSession` 持久化 `AutoContextMemory`（它实现了 `StateModule` 接口）
- 每个 session 一个 JSON 文件，存储在 `./sessions/{sessionId}.json`
- 启动时自动加载已有 session
- 关键：`AutoContextMemory` 继承 `StateModuleBase`，天然支持序列化

### ChatController.java
- 注入 ChatService
- 实现上述 REST 接口

## 6. 关键注意事项

- **ReActAgent 是 per-session 的**：每个会话需要独立的 Agent 和 AutoContextMemory 实例
- **`agent.call()` 是 reactive 的**（返回 `Mono<Msg>`），需要 `.block()` 转为同步
- **AutoContextMemory 需要用 `AutoContextHook`**：在 ReActAgent 构建时加上 `.hook(new AutoContextHook())`，确保压缩在每次推理前自动触发
- **低阈值配置**：POC 阶段设置 `msgThreshold=10`，方便快速看到压缩效果
- **Model 兼容性**：需要确认 `OpenAIChatModel` 和 `DashScopeChatModel` 的确切类路径（从 agentscope 1.0.10 中），可能需要根据实际 Maven 依赖微调

## 7. 需要修改的文件

| 文件 | 操作 |
|------|------|
| `backend/build.gradle` | 添加 agentscope 依赖 |
| `backend/src/main/resources/application.yml` | 添加配置项 |
| `backend/src/main/java/com/lossless/backend/config/AgentScopeConfig.java` | 新建 |
| `backend/src/main/java/com/lossless/backend/controller/ChatController.java` | 新建 |
| `backend/src/main/java/com/lossless/backend/service/ChatService.java` | 新建 |
| `backend/src/main/java/com/lossless/backend/service/SessionManager.java` | 新建 |
| `backend/src/main/java/com/lossless/backend/dto/ChatRequest.java` | 新建 |
| `backend/src/main/java/com/lossless/backend/dto/ChatResponse.java` | 新建 |
| `backend/src/main/java/com/lossless/backend/dto/SessionResponse.java` | 新建 |
| `backend/src/main/java/com/lossless/backend/dto/ContextViewResponse.java` | 新建 |
| `frontend/` | Vite + React 项目初始化 |
| `frontend/vite.config.js` | 配置 API 代理 |
| `frontend/src/App.jsx` | 根布局组件 |
| `frontend/src/api/client.js` | API 调用封装 |
| `frontend/src/components/ChatPanel.jsx` | 聊天面板 |
| `frontend/src/components/ContextPanel.jsx` | 上下文查看面板 |
| `frontend/src/components/MessageBubble.jsx` | 消息气泡 |
| `frontend/src/components/SessionList.jsx` | 会话列表 |
| `frontend/src/components/CompressionEvent.jsx` | 压缩事件卡片 |
| `frontend/src/styles/index.css` | 全局样式 |

## 8. 前端实现（React + Vite）

### 8.1 初始化

在 `frontend/` 目录下用 Vite 创建 React 项目：

```
cd frontend
npm create vite@latest . -- --template react
npm install
```

### 8.2 文件结构

```
frontend/
├── package.json
├── vite.config.js                # 代理配置：/api -> localhost:8080
├── index.html
├── src/
│   ├── main.jsx
│   ├── App.jsx                   # 根组件，路由/布局
│   ├── api/
│   │   └── client.js             # fetch 封装，调用后端 API
│   ├── components/
│   │   ├── ChatPanel.jsx         # 聊天面板（消息列表 + 输入框）
│   │   ├── ContextPanel.jsx      # 上下文查看面板（核心展示）
│   │   ├── MessageBubble.jsx     # 单条消息气泡
│   │   ├── SessionList.jsx       # 会话列表侧栏
│   │   └── CompressionEvent.jsx  # 压缩事件卡片
│   └── styles/
│       └── index.css             # 全局样式
```

### 8.3 页面布局

左右分栏布局：

```
┌──────────────┬─────────────────────────────────┐
│  会话列表     │         聊天面板                 │
│              │  ┌─────────────────────────┐    │
│ [+ 新会话]   │  │  消息列表（上下滚动）      │    │
│              │  │  user: xxx               │    │
│ session-1    │  │  assistant: xxx           │    │
│ session-2    │  │  ...                     │    │
│              │  └─────────────────────────┘    │
│              │  ┌─────────────────────────┐    │
│              │  │  [输入框] [发送]           │    │
│              │  └─────────────────────────┘    │
├──────────────┴─────────────────────────────────┤
│              上下文查看面板                       │
│  ┌────────────────┐  ┌──────────────────────┐  │
│  │ Working Memory  │  │  Original Memory     │  │
│  │ (压缩后, LLM看) │  │  (完整历史)           │  │
│  └────────────────┘  └──────────────────────┘  │
│  ┌─────────────────────────────────────────┐   │
│  │  Compression Events (压缩事件列表)         │   │
│  │  策略类型 | 时间 | 压缩消息数 | token节省   │   │
│  └─────────────────────────────────────────┘   │
│  ┌─────────────────────────────────────────┐   │
│  │  Offloaded Context (按 UUID 查看原文)     │   │
│  └─────────────────────────────────────────┘   │
└───────────────────────────────────────────────┘
```

### 8.4 核心组件职责

#### App.jsx
- 左右分栏布局
- 管理当前选中 sessionId
- 顶部：SessionList
- 中部：ChatPanel
- 底部：ContextPanel（可折叠）

#### ChatPanel.jsx
- 显示当前会话的消息列表
- 底部输入框 + 发送按钮
- 发送消息调用 `POST /api/chat`
- 加载状态显示（等待 AI 回复时）

#### ContextPanel.jsx
- 两个 Tab：「Working Memory」/「Original Memory」对比查看
- 每个 Tab 中按时间展示消息列表，用颜色/图标区分 user/assistant/tool 角色
- 被压缩/offload 的消息显示特殊标记（如折叠线 + UUID）
- 压缩事件时间线列表
- 点击 offload UUID 可展开查看原文
- 发送完每条消息后自动刷新 context 数据

#### SessionList.jsx
- 显示所有会话列表（`GET /api/sessions`）
- 新建会话按钮（`POST /api/sessions`）
- 删除会话按钮（`DELETE /api/sessions/{id}`）
- 选中高亮当前会话

#### api/client.js
```js
const BASE = '/api';
export const createSession = () => fetch(`${BASE}/sessions`, { method: 'POST' }).then(r => r.json());
export const getSessions = () => fetch(`${BASE}/sessions`).then(r => r.json());
export const deleteSession = (id) => fetch(`${BASE}/sessions/${id}`, { method: 'DELETE' });
export const chat = (sessionId, message) =>
  fetch(`${BASE}/chat`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ sessionId, message })
  }).then(r => r.json());
export const getContext = (sessionId) => fetch(`${BASE}/context/${sessionId}`).then(r => r.json());
export const triggerCompress = (sessionId) =>
  fetch(`${BASE}/context/${sessionId}/compress`, { method: 'POST' }).then(r => r.json());
```

#### vite.config.js
- 开发时配置 proxy：`/api` -> `http://localhost:8080`

### 8.5 关键交互流程

1. 用户打开页面 → 自动加载会话列表
2. 新建/选择会话 → 加载该会话聊天记录 + context
3. 发送消息 → 调用 chat API → 返回后追加到消息列表 → 自动刷新 context panel
4. 查看 context panel → 左右对比 working vs original memory → 看到哪些消息被压缩了
5. 发送足够多消息（>10条）后，working memory 中会显示被压缩的摘要消息
6. 点击 offload 的 UUID 可查看被移出上下文窗口的原始内容

### 8.6 前端文件清单

| 文件 | 操作 |
|------|------|
| `frontend/` | 新建 Vite + React 项目 |
| `frontend/vite.config.js` | 配置 API 代理 |
| `frontend/src/App.jsx` | 根布局组件 |
| `frontend/src/api/client.js` | API 调用封装 |
| `frontend/src/components/ChatPanel.jsx` | 聊天面板 |
| `frontend/src/components/ContextPanel.jsx` | 上下文查看面板 |
| `frontend/src/components/MessageBubble.jsx` | 消息气泡 |
| `frontend/src/components/SessionList.jsx` | 会话列表 |
| `frontend/src/components/CompressionEvent.jsx` | 压缩事件卡片 |
| `frontend/src/styles/index.css` | 全局样式 |

## 9. 6 种压缩策略测试 & Demo 查看功能

### 9.1 目标

为 AutoContextMemory 的 6 种压缩策略各创建一个测试场景，通过后端集成测试生成持久化 JSON 数据，前端新增 Compression Demo 页面可加载任意策略的上下文进行查看对比。

**核心原则：正常聊天逻辑完全不动。**

### 9.2 6 种压缩策略及触发条件

| # | 策略名 | 触发条件 |
|---|--------|----------|
| 1 | `TOOL_INVOCATION_COMPRESS` | 连续 tool 消息 ≥ `minConsecutiveToolMessages`（默认 6），在 `lastKeep` 保护区之前 |
| 2 | `LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION` | 消息 > `largePayloadThreshold`，在 `lastKeep` 保护区之前 |
| 3 | `LARGE_MESSAGE_OFFLOAD` | 同上但无 `lastKeep` 保护 |
| 4 | `PREVIOUS_ROUND_CONVERSATION_SUMMARY` | 前几轮对话需要被摘要压缩 |
| 5 | `CURRENT_ROUND_LARGE_MESSAGE_SUMMARY` | 当前轮次中有大消息需要摘要 |
| 6 | `CURRENT_ROUND_MESSAGE_COMPRESS` | 当前轮次所有消息需要压缩 |

通用触发前提：`msgCount >= msgThreshold AND tokenCount >= maxToken * tokenRatio`

### 9.3 实现方式

#### 后端测试生成数据

通过 Spring Boot 集成测试（`@SpringBootTest`）直接调用 AgentScope API，无需经过 HTTP 层：

1. 注入 `chatModel` Bean
2. 为每个策略构造不同的 `AutoContextConfig`（自定义 `msgThreshold`、`lastKeep`、`tokenRatio`、`largePayloadThreshold`、`minConsecutiveToolMessages` 等参数）
3. 用该 config 创建 `AutoContextMemory` + `ReActAgent`（策略 1 注册 `MockTools`）
4. 按预定义消息序列逐条调用 `agent.call().block()`
5. 调用完成后用 `JsonSession` 保存 agent 状态，同时用 Jackson 写出 `config.json`

输出目录结构：

```
backend/test-results/
├── TOOL_INVOCATION_COMPRESS/
│   ├── config.json          # 该策略使用的 AutoContextConfig 参数
│   └── (JsonSession 保存的 session 文件)
├── LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION/
│   ├── config.json
│   └── (session 文件)
├── LARGE_MESSAGE_OFFLOAD/
│   ├── config.json
│   └── (session 文件)
├── PREVIOUS_ROUND_CONVERSATION_SUMMARY/
│   ├── config.json
│   └── (session 文件)
├── CURRENT_ROUND_LARGE_MESSAGE_SUMMARY/
│   ├── config.json
│   └── (session 文件)
└── CURRENT_ROUND_MESSAGE_COMPRESS/
    ├── config.json
    └── (session 文件)
```

#### 各策略测试配置和消息序列

**Strategy 1 (TOOL_INVOCATION_COMPRESS)**
```
config: msgThreshold=8, lastKeep=2, tokenRatio=0.2, maxToken=4096,
       minConsecutiveToolMessages=3, largePayloadThreshold=99999, registerTools=true
messages: 6 条触发工具调用的消息（search/calculate/lookup）→ 触发压缩
```

**Strategy 2 (LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION)**
```
config: msgThreshold=6, lastKeep=4, tokenRatio=0.3, maxToken=4096,
       largePayloadThreshold=500, minConsecutiveToolMessages=100
messages: 3 条要求写长文的指令 + 3 条短消息 → lastKeep=4 保护最新 4 条，旧的大消息被 offload
```

**Strategy 3 (LARGE_MESSAGE_OFFLOAD 无保护)**
```
config: msgThreshold=6, lastKeep=10, tokenRatio=0.3, maxToken=4096,
       largePayloadThreshold=200, minConsecutiveToolMessages=100
messages: 3 条长文 + 3 条短消息 → 所有消息都在 lastKeep=10 保护区内 → Strategy 2 跳过 → Strategy 3 触发
```

**Strategy 4 (PREVIOUS_ROUND_CONVERSATION_SUMMARY)**
```
config: msgThreshold=6, lastKeep=2, tokenRatio=0.3, maxToken=4096,
       largePayloadThreshold=99999, minConsecutiveToolMessages=100
messages: 8 条短问答 → 无工具无大消息 → 前 1-3 策略全部跳过 → Strategy 4 摘要历史对话
```

**Strategy 5 (CURRENT_ROUND_LARGE_MESSAGE_SUMMARY)**
```
config: msgThreshold=4, lastKeep=2, tokenRatio=0.3, maxToken=4096,
       largePayloadThreshold=300, minConsecutiveToolMessages=100
messages: 3 条短消息 + 1 条要求长回复 + 1 条短消息 → 当前轮有大消息但不是最后一条 → Strategy 5 触发
```

**Strategy 6 (CURRENT_ROUND_MESSAGE_COMPRESS)**
```
config: msgThreshold=6, lastKeep=4, tokenRatio=0.3, maxToken=4096,
       largePayloadThreshold=99999, minConsecutiveToolMessages=100
messages: 6 条短消息 → 前 5 策略全部跳过 → Strategy 6 压缩当前轮
```

### 9.4 后端 Demo API

新增 3 个端点，**不修改任何已有端点**：

| 端点 | 方法 | 说明 |
|------|------|------|
| `/api/demo/strategies` | GET | 列出 6 个策略及其数据状态（是否已有测试数据） |
| `/api/demo/{strategyName}` | GET | 加载策略的 session，用对应 config 重建上下文，返回 `ContextViewResponse` |
| `/api/demo/{strategyName}/config` | GET | 返回策略的 `config.json`（用于前端展示测试参数） |

核心加载逻辑（`ChatService.getDemoContext`）：

1. 读取 `test-results/{strategyName}/config.json`
2. 用 config 参数重建 `AutoContextConfig` → 创建 `AutoContextMemory`
3. 创建 `ReActAgent` 并通过 `JsonSession` 从策略目录加载 session 状态
4. 调用 `memory.getMessages()` / `getCompressionEvents()` 等构建 `ContextViewResponse` 返回

### 9.5 前端 Compression Demo 页面

#### 布局

```
┌─────────────────────────────────────────────────┐
│  [Chat]  [Compression Demo]        ← 顶部 Tab   │
├──────────────┬──────────────────────────────────┤
│  策略列表     │        策略详情                   │
│              │  ┌──────────────────────────┐    │
│ 1. Tool Inv.. │  │ Test Config (参数表格)    │    │
│ 2. Large Msg.. │  └──────────────────────────┘    │
│ 3. Large Msg.. │  ┌──────────────────────────┐    │
│ 4. Prev Round.. │  │ Compression Events       │    │
│ 5. Cur Round.. │  │ 策略 | 时间 | token 节省  │    │
│ 6. Cur Round.. │  └──────────────────────────┘    │
│              │  ┌────────────┬───────────────┐  │
│              │  │ Working    │ Original      │  │
│              │  │ Memory     │ Memory        │  │
│              │  └────────────┴───────────────┘  │
│              │  ┌──────────────────────────┐    │
│              │  │ Offloaded Context         │    │
│              │  └──────────────────────────┘    │
└──────────────┴──────────────────────────────────┘
```

#### 交互流程

1. 用户点击 **Compression Demo** Tab
2. 左侧显示 6 个策略，标记是否已有测试数据
3. 点击某个策略 → 后端加载 session + config → 返回上下文
4. 右侧展示：测试配置参数 → 压缩事件 → Working vs Original Memory 对比 → Offloaded Context

### 9.6 文件变更清单

**新建（3 个文件）：**

| 文件 | 说明 |
|------|------|
| `backend/src/main/java/.../tools/MockTools.java` | 3 个 `@Tool` 方法（mock_search / mock_calculate / mock_lookup） |
| `backend/src/test/java/.../StrategyCompressionTest.java` | 6 个 `@Test`，每个策略独立测试，输出到 `test-results/` |
| `frontend/src/components/DemoViewer.jsx` | 策略选择器 + 上下文展示面板 |

**修改（5 个文件，均不改变正常聊天逻辑）：**

| 文件 | 改动 |
|------|------|
| `ChatService.java` | 新增 `listDemoStrategies()`、`getDemoConfig()`、`getDemoContext()` |
| `ChatController.java` | 新增 3 个 `/api/demo/*` 端点 |
| `frontend/src/api/client.js` | 新增 `getDemoStrategies()`、`getDemoContext()` |
| `frontend/src/App.jsx` | 顶部增加 Chat / Compression Demo Tab 切换 |
| `frontend/src/styles/index.css` | 新增 app-tabs、demo-viewer、demo-config 样式 |

### 9.7 使用方式

```bash
# 1. 运行测试生成数据（需要 OPENAI_API_KEY）
cd backend
export OPENAI_API_KEY=your-key
./gradlew test --tests StrategyCompressionTest

# 2. 启动后端
./gradlew bootRun

# 3. 启动前端
cd frontend && npm run dev

# 4. 浏览器打开，点击 Compression Demo Tab，选择策略查看
```

## 10. 验证方式

### 基础功能验证

1. 启动后端，设置 `OPENAI_API_KEY` 环境变量
2. `POST /api/sessions` 创建会话
3. `POST /api/chat` 发送多条消息（超过 10 条触发压缩）
4. `GET /api/context/{sessionId}` 查看 workingMemory vs originalMemory，确认压缩生效
5. 重启应用，验证 session 从 JSON 文件恢复
6. 继续聊天，验证恢复后的上下文连贯性

### 压缩策略测试验证

1. 设置 `OPENAI_API_KEY`，运行 `./gradlew test --tests StrategyCompressionTest`
2. 检查 `test-results/` 目录下 6 个策略文件夹均包含 `config.json` 和 session 文件
3. 启动后端，调用 `GET /api/demo/strategies` 确认 6 个策略均标记 `hasData: true`
4. 逐个调用 `GET /api/demo/{strategyName}` 确认返回 `ContextViewResponse` 且 `compressionEvents` 包含对应策略名
5. 前端点击 Compression Demo Tab，选择每个策略，确认展示正常（config 参数 + 压缩事件 + memory 对比）
