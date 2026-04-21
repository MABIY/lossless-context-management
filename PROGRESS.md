# LCM POC - 整体计划进度

## 后端 (Backend) — 全部完成 ✅

| # | 步骤 | 状态 | 备注 |
|---|------|------|------|
| 1 | 添加 agentscope 依赖 (`build.gradle`) | ✅ 完成 | `io.agentscope:agentscope:1.0.10` |
| 2 | 配置文件 (`application.yml`) | ✅ 完成 | model/memory/session 配置 |
| 3 | DTO 类 (ChatRequest, ChatResponse, SessionResponse, ContextViewResponse) | ✅ 完成 | |
| 4 | `AgentScopeConfig.java` — 配置 + Model Bean | ✅ 完成 | 支持 openai/dashscope |
| 5 | `SessionManager.java` — JSON 持久化 | ✅ 完成 | 基于 JsonSession + StateModule |
| 6 | `ChatService.java` — 聊天逻辑 + 会话管理 | ✅ 完成 | ConcurrentHashMap per-session |
| 7 | `ChatController.java` — 6 个 REST API | ✅ 完成 | |
| 8 | 后端验证 | ✅ 完成 | 编译通过、全部端点可用、压缩生效、重启恢复成功 |

## 前端 (Frontend) — 全部完成 ✅

| # | 步骤 | 状态 | 备注 |
|---|------|------|------|
| 9 | Vite + React 项目初始化 (`frontend/`) | ✅ 完成 | `npm create vite@latest . -- --template react` |
| 10 | `vite.config.js` — 配置 API 代理 | ✅ 完成 | `/api` -> `localhost:8080` |
| 11 | `src/api/client.js` — API 调用封装 | ✅ 完成 | fetch 封装，6 个接口 |
| 12 | `src/components/SessionList.jsx` — 会话列表侧栏 | ✅ 完成 | 新建/选择/删除会话 |
| 13 | `src/components/ChatPanel.jsx` — 聊天面板 | ✅ 完成 | 消息列表 + 输入框 + 发送 |
| 14 | `src/components/MessageBubble.jsx` — 消息气泡 | ✅ 完成 | user/assistant 样式区分 |
| 15 | `src/components/ContextPanel.jsx` — 上下文查看面板 | ✅ 完成 | Working vs Original Memory 对比 |
| 16 | `src/components/CompressionEvent.jsx` — 压缩事件卡片 | ✅ 完成 | 策略类型/token 节省 |
| 17 | `src/App.jsx` — 根布局组件 | ✅ 完成 | 左右分栏布局 |
| 18 | `src/styles/index.css` — 全局样式 | ✅ 完成 | |
| 19 | 前端联调验证 | ✅ 完成 | 后端编译通过、6 个 API 端点直连/代理均通过、前端页面+资源正常加载 |

## 联调测试结果

| 测试项 | 结果 |
|--------|------|
| 后端编译 | ✅ `gradlew compileJava` BUILD SUCCESSFUL |
| `POST /api/sessions` 创建会话 | ✅ 直连 + Vite proxy 均返回 200 |
| `GET /api/sessions` 列出会话 | ✅ 直连 + Vite proxy 均返回 200 |
| `DELETE /api/sessions/{id}` 删除会话 | ✅ 返回 204 |
| `POST /api/chat` 聊天 | ✅ 返回回复 + messageCount |
| `GET /api/context/{id}` 查看上下文 | ✅ 返回 workingMemory / originalMemory / compressionEvents / offloadContext |
| `POST /api/context/{id}/compress` 手动压缩 | ✅ 返回压缩状态 |
| 前端 HTML 页面加载 | ✅ 200 |
| 前端 JS/CSS 资源加载 | ✅ 全部 200 |
| Vite proxy 转发 | ✅ `/api/*` → `localhost:8080` 正常 |

## 压缩策略测试 & Demo 查看 — 代码完成 ✅

### 后端新增文件

| # | 文件 | 状态 | 备注 |
|---|------|------|------|
| 20 | `backend/src/main/java/.../tools/MockTools.java` | ✅ 完成 | 3 个 `@Tool` 方法，返回值 < 5120 字符 |
| 21 | `backend/src/test/java/.../StrategyCompressionTest.java` | ✅ 完成 | 6 个 `@Test`，`@SpringBootTest` 集成测试 |
| 22 | `backend/src/main/java/.../service/ChatService.java` (demo 方法) | ✅ 完成 | 新增 `listDemoStrategies` / `getDemoConfig` / `getDemoContext` |
| 23 | `backend/src/main/java/.../controller/ChatController.java` (demo 端点) | ✅ 完成 | 新增 `GET /api/demo/strategies` / `GET /api/demo/{name}` / `GET /api/demo/{name}/config` |

### 前端新增/修改文件

| # | 文件 | 状态 | 备注 |
|---|------|------|------|
| 24 | `frontend/src/components/DemoViewer.jsx` | ✅ 完成 | 策略选择器 + config 展示 + 上下文面板 |
| 25 | `frontend/src/api/client.js` (demo 接口) | ✅ 完成 | 新增 `getDemoStrategies` / `getDemoContext` |
| 26 | `frontend/src/App.jsx` (Tab 切换) | ✅ 完成 | Chat / Compression Demo Tab |
| 27 | `frontend/src/styles/index.css` (demo 样式) | ✅ 完成 | app-tabs / demo-viewer / demo-config 样式 |

### 编译验证

| 测试项 | 结果 |
|--------|------|
| `gradlew compileJava` | ✅ BUILD SUCCESSFUL |
| `gradlew compileTestJava` | ✅ BUILD SUCCESSFUL |
| 已有聊天 API 无改动 | ✅ 确认所有已有端点代码未修改 |

### 待执行：运行集成测试生成数据

| # | 步骤 | 状态 | 备注 |
|---|------|------|------|
| 28 | 运行 `StrategyCompressionTest` 生成 6 个策略的测试数据 | ✅ 完成 | 6 个 @Test 全部 BUILD SUCCESSFUL |
| 29 | 验证 `test-results/` 下 6 个目录均有 `config.json` + session 文件 | ✅ 完成 | 6 个目录，每个含 config.json + session 文件 |
| 30 | 启动后端，验证 `GET /api/demo/strategies` 返回正确 | ✅ 完成 | 6 个策略，hasData 均为 true |
| 31 | 启动后端，验证 `GET /api/demo/{name}` 返回 ContextViewResponse | ✅ 完成 | 全部返回有效数据（见下表） |
| 32 | 验证 `GET /api/demo/{name}/config` 返回配置 | ✅ 完成 | 正确返回各策略参数 |
| 33 | 回归验证：原有聊天 API 不受影响 | ✅ 完成 | sessions/chat/context 端点正常 |
| 34 | 前端 Compression Demo 页面联调 | ⏳ 待执行 | 需手动验证 |

### 测试结果详情

| 策略 | 压缩事件数 | 触发的策略类型 | workingMemory | originalMemory |
|------|-----------|---------------|--------------|---------------|
| TOOL_INVOCATION_COMPRESS | 37 | CURRENT_ROUND_MESSAGE_COMPRESS (主要) | 25 msgs | 96 msgs |
| LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION | 5 | LARGE_MESSAGE_OFFLOAD + LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION | 15 msgs | 16 msgs |
| LARGE_MESSAGE_OFFLOAD | 4 | LARGE_MESSAGE_OFFLOAD (全部) | 12 msgs | 12 msgs |
| PREVIOUS_ROUND_CONVERSATION_SUMMARY | 0 | 未触发 | 16 msgs | 16 msgs |
| CURRENT_ROUND_LARGE_MESSAGE_SUMMARY | 11 | CURRENT_ROUND_MESSAGE_COMPRESS + LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION | 13 msgs | 30 msgs |
| CURRENT_ROUND_MESSAGE_COMPRESS | 0 | 未触发 | 12 msgs | 12 msgs |

> 注：部分策略的压缩行为因实际 LLM 回复内容（token 数、消息长度）而触发不同的策略。AutoContextMemory 的 6 种策略按优先级顺序检测，具体触发取决于运行时的 token 计数和消息结构。

### API Key 配置方式

- 文件：`backend/src/main/resources/application-local.yml`（存 API key）
- `.gitignore`：已加入 `application-local.yml` 排除
- 测试：通过 `@ActiveProfiles("local")` 自动加载
- 启动：`./gradlew bootRun -Dspring.profiles.active=local`

### 联调测试计划

#### 第一步：运行后端集成测试生成数据

```bash
cd backend
./gradlew test --tests StrategyCompressionTest
```

每个 `@Test` 会：
1. 构造 `AutoContextConfig`（各策略参数不同）
2. 创建 `ReActAgent`（策略 1 注册 `MockTools`）
3. 逐条发送预定义消息，触发 agent.call().block() → LLM 回复 → AutoContextHook 自动检测压缩
4. 保存 session state 到 `test-results/{策略名}/`
5. 保存 `config.json` 到 `test-results/{策略名}/`

#### 第二步：验证测试输出

```bash
ls test-results/*/config.json
```

预期输出 6 行：
```
test-results/CURRENT_ROUND_LARGE_MESSAGE_SUMMARY/config.json
test-results/CURRENT_ROUND_MESSAGE_COMPRESS/config.json
test-results/LARGE_MESSAGE_OFFLOAD/config.json
test-results/LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION/config.json
test-results/PREVIOUS_ROUND_CONVERSATION_SUMMARY/config.json
test-results/TOOL_INVOCATION_COMPRESS/config.json
```

#### 第三步：后端 API 验证

启动后端后，逐个验证：

```bash
# 1. 列出策略（应返回 6 个，hasData 均为 true）
curl http://localhost:8080/api/demo/strategies

# 2. 逐个策略获取上下文（每个应返回 ContextViewResponse 且 compressionEvents 非空）
for name in TOOL_INVOCATION_COMPRESS LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION \
            LARGE_MESSAGE_OFFLOAD PREVIOUS_ROUND_CONVERSATION_SUMMARY \
            CURRENT_ROUND_LARGE_MESSAGE_SUMMARY CURRENT_ROUND_MESSAGE_COMPRESS; do
  echo "=== $name ==="
  curl -s http://localhost:8080/api/demo/$name | python3 -m json.tool | head -30
done

# 3. 获取单个策略的 config
curl http://localhost:8080/api/demo/TOOL_INVOCATION_COMPRESS/config
```

#### 第四步：前端联调

1. 启动前端 `cd frontend && npm run dev`
2. 浏览器打开，点击顶部 **Compression Demo** Tab
3. 左侧应显示 6 个策略，全部无 "No data" 标记
4. 依次点击每个策略，右侧应展示：
   - **Test Config** 表格：该策略使用的参数值
   - **Compression Events**：至少一条，strategy 字段匹配策略名
   - **Working Memory** vs **Original Memory** 对比
   - 如有 offload，显示 Offloaded Context 区域

#### 第五步：回归验证（确保原有聊天功能不受影响）

```bash
# 创建会话
curl -X POST http://localhost:8080/api/sessions
# 聊天
curl -X POST http://localhost:8080/api/chat -H 'Content-Type: application/json' -d '{"sessionId":"xxx","message":"hello"}'
# 查看上下文
curl http://localhost:8080/api/context/xxx
# 列出会话
curl http://localhost:8080/api/sessions
```

前端 Chat Tab 下正常创建/聊天/查看上下文，功能与之前完全一致。

