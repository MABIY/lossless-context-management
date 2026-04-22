package com.lossless.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lossless.backend.tools.MockTools;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.memory.autocontext.AutoContextConfig;
import io.agentscope.core.memory.autocontext.AutoContextHook;
import io.agentscope.core.memory.autocontext.AutoContextMemory;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.model.Model;
import io.agentscope.core.session.JsonSession;
import io.agentscope.core.tool.Toolkit;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 6 种压缩策略测试 — 每种只触发一次，避免二次压缩。
 *
 * 关键设计：
 * - tokenRatio=0.95 + maxToken=9999999 → 禁用 token 阈值门控
 * - largePayloadThreshold=9999999 → 防止 context_reload 大 JSON 触发策略 2/3
 * - minCompressionTokenThreshold=999999 → 防止策略 4
 * - 只保留目标策略的阈值参数可触发
 */
@SpringBootTest
@ActiveProfiles("local")
class StrategyCompressionTest {

    @Autowired
    private Model chatModel;

    private Path getOutputDir(String strategyName) throws Exception {
        Path dir = Path.of("test-results").resolve(strategyName);
        Files.createDirectories(dir);
        return dir;
    }

    private void saveConfig(Path dir, AutoContextConfig config, String strategyName) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        Map<String, Object> configMap = new TreeMap<>();
        configMap.put("strategyName", strategyName);
        configMap.put("msgThreshold", config.getMsgThreshold());
        configMap.put("lastKeep", config.getLastKeep());
        configMap.put("tokenRatio", config.getTokenRatio());
        configMap.put("maxToken", config.getMaxToken());
        configMap.put("largePayloadThreshold", config.getLargePayloadThreshold());
        configMap.put("minConsecutiveToolMessages", config.getMinConsecutiveToolMessages());
        configMap.put("minCompressionTokenThreshold", config.getMinCompressionTokenThreshold());
        mapper.writerWithDefaultPrettyPrinter().writeValue(dir.resolve("config.json").toFile(), configMap);
    }

    private Object[] buildAgentWithMemory(AutoContextConfig config, boolean registerTools, String systemPrompt) {
        AutoContextMemory memory = new AutoContextMemory(config, chatModel);
        Toolkit toolkit = new Toolkit();
        if (registerTools) {
            toolkit.registerTool(new MockTools());
        }
        ReActAgent agent = ReActAgent.builder()
                .name("Assistant")
                .sysPrompt(systemPrompt)
                .model(chatModel)
                .memory(memory)
                .toolkit(toolkit)
                .hook(new AutoContextHook())
                .build();
        return new Object[]{agent, memory};
    }

    private ReActAgent buildAgent(AutoContextConfig config, boolean registerTools) {
        return (ReActAgent) buildAgentWithMemory(config, registerTools,
                "你是一个有帮助的助手。请用中文回答。")[0];
    }

    private ReActAgent buildAgent(AutoContextConfig config, boolean registerTools, String systemPrompt) {
        return (ReActAgent) buildAgentWithMemory(config, registerTools, systemPrompt)[0];
    }

    private void sendUserMessage(ReActAgent agent, String text) {
        Msg userMsg = Msg.builder()
                .name("user")
                .role(MsgRole.USER)
                .textContent(text)
                .build();
        agent.call(List.of(userMsg)).block();
    }

    // ========== Strategy 1: TOOL_INVOCATION_COMPRESS ==========
    // 连续 tool 消息 >= minConsecutiveToolMessages(3) 时触发
    // 防二次：largePayloadThreshold=9999999 防止 context_reload 大 JSON 触发策略 2/3

    @Test
    void testStrategy1_ToolInvocationCompress() throws Exception {
        String strategyName = "TOOL_INVOCATION_COMPRESS";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(8)
                .lastKeep(4)
                .tokenRatio(0.95)
                .maxToken(9999999)
                .minConsecutiveToolMessages(1)     // consecutiveCount > 1 即 >= 2 条连续 tool 消息
                .largePayloadThreshold(9999999)    // 防止 context_reload 触发策略 2/3
                .minCompressionTokenThreshold(50)  // 策略 1 内部也检查此阈值，需足够低
                .build();

        ReActAgent agent = buildAgent(config, true);

        String[] messages = {
                "请帮我搜索一下关于机器学习基础的信息",
                "帮我计算一下 234 乘以 567 等于多少",
                "帮我查一下递归的定义",
                "搜索一下神经网络架构相关的内容",
                "计算一下 144 的平方根是多少",
                "查一下函数式编程的概念"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        JsonSession jsonSession = new JsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);
        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 2: LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION ==========
    // 消息 > largePayloadThreshold，在 lastKeep 保护区之前，被 offload
    // 防二次：offload 后消息变小（preview），不再 > largePayloadThreshold

    @Test
    void testStrategy2_LargeMessageOffloadWithProtection() throws Exception {
        String strategyName = "LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(4)                     // 保护最新 4 条消息
                .tokenRatio(0.95)
                .maxToken(9999999)
                .largePayloadThreshold(500)      // 策略 2 目标阈值
                .minConsecutiveToolMessages(100)
                .minCompressionTokenThreshold(999999)
                .build();

        ReActAgent agent = buildAgent(config, false);

        String[] messages = {
                "请详细写一篇关于计算机发展史的文章，从1940年代到现在，涵盖每个十年、重要发明、关键人物，以及硬件和软件的演变，至少800字。",
                "请写一篇关于互联网发展史的长文，从ARPANET到现代互联网，涵盖协议、浏览器、搜索引擎、社交媒体和移动互联网革命，至少800字。",
                "请详细介绍编程语言的演进历史，从汇编语言到现代高级语言，至少介绍20种语言的起源、用途和影响力，至少800字。",
                "你好，今天天气怎么样？",
                "讲个笑话吧。",
                "谢谢，就这些了。"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        JsonSession jsonSession = new JsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);
        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 3: LARGE_MESSAGE_OFFLOAD (无保护) ==========
    // lastKeep 足够大使策略 2 跳过 → 策略 3 无保护直接 offload
    // 防二次：同策略 2，offload 后消息变小

    @Test
    void testStrategy3_LargeMessageOffloadNoProtection() throws Exception {
        String strategyName = "LARGE_MESSAGE_OFFLOAD";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(10)                    // 所有消息在保护区 → 策略 2 跳过
                .tokenRatio(0.95)
                .maxToken(9999999)
                .largePayloadThreshold(200)      // 策略 3 目标阈值
                .minConsecutiveToolMessages(100)
                .minCompressionTokenThreshold(999999)
                .build();

        ReActAgent agent = buildAgent(config, false);

        String[] messages = {
                "请详细解释量子力学的核心概念，包括波粒二象性、海森堡不确定性原理、薛定谔方程、量子纠缠和量子隧穿效应，至少600字。",
                "请详细对比关系型数据库和NoSQL数据库，涵盖ACID、BASE、CAP定理、一致性模型，以及各自的应用场景，至少600字。",
                "请详细解释神经网络的工作原理，从感知机到深度学习，涵盖反向传播、激活函数、优化器、正则化，以及CNN、RNN、Transformer等架构，至少600字。",
                "2加2等于几？",
                "给我讲个短笑话。",
                "今天星期几？"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        JsonSession jsonSession = new JsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);
        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 4: PREVIOUS_ROUND_CONVERSATION_SUMMARY ==========
    // 使用工具但禁用策略 1（minConsecutiveToolMessages=100），使工具消息保留
    // 策略 4 会找到 USER → (tool_use → tool_result) → ASSISTANT 的非相邻对
    // 防二次：3 轮 12 条消息，msgThreshold=12 → 只触发一次，压缩后 10 < 12

    @Test
    void testStrategy4_PreviousRoundConversationSummary() throws Exception {
        String strategyName = "PREVIOUS_ROUND_CONVERSATION_SUMMARY";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(12)                   // 3 轮 12 条消息刚好触发
                .lastKeep(4)                       // 保护最新 4 条消息（第 3 轮）
                .tokenRatio(0.95)
                .maxToken(9999999)
                .largePayloadThreshold(9999999)    // 不触发策略 2/3
                .minConsecutiveToolMessages(100)    // 不触发策略 1
                .minCompressionTokenThreshold(50)   // 策略 4 目标阈值
                .build();

        // 使用工具，但策略 1 被禁用 → 工具消息保留 → 策略 4 能找到非相邻 user-assistant 对
        Object[] pair = buildAgentWithMemory(config, true,
                "你是一个有帮助的助手。请用中文回答。");
        ReActAgent agent = (ReActAgent) pair[0];
        AutoContextMemory memory = (AutoContextMemory) pair[1];

        String[] messages = {
                "请帮我搜索一下关于机器学习基础的信息",
                "帮我计算一下 234 乘以 567 等于多少",
                "帮我查一下递归的定义"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        // 手动触发：3 轮 12 条消息 >= 12 阈值，策略 4 摘要第 1 轮
        // 压缩后 10 条 < 12 → 不会再次触发
        memory.compressIfNeeded();

        JsonSession jsonSession = new JsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);
        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 5: CURRENT_ROUND_LARGE_MESSAGE_SUMMARY ==========
    // 当前轮次中有大消息（> largePayloadThreshold）但不是最后一条 → 策略 5 触发
    // 防二次：大消息被摘要后变小，不再 > largePayloadThreshold

    @Test
    void testStrategy5_CurrentRoundLargeMessageSummary() throws Exception {
        String strategyName = "CURRENT_ROUND_LARGE_MESSAGE_SUMMARY";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(2)
                .tokenRatio(0.95)
                .maxToken(9999999)
                .largePayloadThreshold(300)      // 策略 5 目标阈值
                .minConsecutiveToolMessages(100)
                .minCompressionTokenThreshold(999999)
                .build();

        Object[] pair = buildAgentWithMemory(config, false,
                "你是一个有帮助的助手。请用中文回答。");
        ReActAgent agent = (ReActAgent) pair[0];
        AutoContextMemory memory = (AutoContextMemory) pair[1];

        // 前 2 轮：短回答（不触发 largePayloadThreshold）
        // 第 3 轮：长回答（> 300 chars）→ 策略 5 在手动 compressIfNeeded() 时触发
        String[] messages = {
                "你好，请问你是谁？",
                "你能做什么？",
                "请详细分析人工智能的各个分支，包括机器学习、深度学习、自然语言处理、" +
                        "计算机视觉、强化学习，以及在医疗、金融、交通等领域的应用，至少800字。"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        // 手动触发：此时最后一条是 ASSISTANT（长回答），策略 5 可以检测到
        memory.compressIfNeeded();

        JsonSession jsonSession = new JsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);
        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 6: CURRENT_ROUND_MESSAGE_COMPRESS ==========
    // 无工具、无大消息、前 5 策略全部跳过 → 策略 6 压缩当前轮
    // compressIfNeeded() 在 PreReasoning 时最后一条总是 USER → userIndex==size-1 → 跳过
    // 解决：发送完所有消息后手动调用 memory.compressIfNeeded()

    @Test
    void testStrategy6_CurrentRoundMessageCompress() throws Exception {
        String strategyName = "CURRENT_ROUND_MESSAGE_COMPRESS";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(2)
                .tokenRatio(0.95)
                .maxToken(9999999)
                .largePayloadThreshold(9999999)    // 不触发策略 2/3/5
                .minConsecutiveToolMessages(100)    // 不触发策略 1
                .minCompressionTokenThreshold(999999) // 不触发策略 4
                .build();

        Object[] pair = buildAgentWithMemory(config, false,
                "你是一个有帮助的助手。请用中文回答，每次回答至少写100字，内容要详尽。");
        ReActAgent agent = (ReActAgent) pair[0];
        AutoContextMemory memory = (AutoContextMemory) pair[1];

        String[] messages = {
                "请介绍一下什么是云计算，它的三种服务模式分别是什么？",
                "请解释一下什么是微服务架构，它和单体架构有什么区别？",
                "请介绍一下Docker容器技术的基本概念和主要优势。",
                "请解释什么是CI/CD，它在软件开发中的作用是什么？",
                "请介绍一下RESTful API的设计原则和最佳实践。",
                "请解释什么是Git分支策略，常见的分支模型有哪些？",
                "请介绍一下敏捷开发方法论，Scrum框架的核心角色和仪式是什么？",
                "请解释什么是负载均衡，常见的负载均衡算法有哪些？",
                "请介绍一下Redis的特点和常见使用场景。",
                "请解释什么是消息队列，它在分布式系统中的作用是什么？"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        // 手动触发：此时最后一条是 ASSISTANT，不是 USER → 策略 6 可以检测到
        memory.compressIfNeeded();

        JsonSession jsonSession = new JsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);
        assertTrue(Files.exists(dir.resolve("config.json")));
    }
}
