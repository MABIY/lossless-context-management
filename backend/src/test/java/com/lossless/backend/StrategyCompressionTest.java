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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("local")
class StrategyCompressionTest {

    @Autowired
    private Model chatModel;

    private static Path testResultsDir;

    @BeforeAll
    static void setup(@TempDir Path tempDir) {
        testResultsDir = tempDir.resolve("strategy-results");
    }

    private Path getOutputDir(String strategyName) throws Exception {
        Path dir = Path.of("test-results").resolve(strategyName);
        Files.createDirectories(dir);
        return dir;
    }

    private JsonSession createJsonSession(Path dir) {
        return new JsonSession(dir);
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
        mapper.writerWithDefaultPrettyPrinter().writeValue(dir.resolve("config.json").toFile(), configMap);
    }

    /**
     * 构建 agent + memory 对，返回 [agent, memory] 以便后续手动触发压缩
     */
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
    // 连续 tool 消息 >= minConsecutiveToolMessages(3)，在 lastKeep 保护区之前

    @Test
    void testStrategy1_ToolInvocationCompress() throws Exception {
        String strategyName = "TOOL_INVOCATION_COMPRESS";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(8)
                .lastKeep(2)
                .tokenRatio(0.2)
                .maxToken(4096)
                .minConsecutiveToolMessages(3)
                .largePayloadThreshold(99999)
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

        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 2: LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION ==========
    // 消息 > largePayloadThreshold，在 lastKeep 保护区之前，大消息被 offload

    @Test
    void testStrategy2_LargeMessageOffloadWithProtection() throws Exception {
        String strategyName = "LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(4)
                .tokenRatio(0.3)
                .maxToken(4096)
                .largePayloadThreshold(500)
                .minConsecutiveToolMessages(100)
                .build();

        ReActAgent agent = buildAgent(config, false);

        // 3 条要求写长文 + 3 条短消息，lastKeep=4 保护最新 4 条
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

        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 3: LARGE_MESSAGE_OFFLOAD (无保护) ==========
    // 消息 > largePayloadThreshold，lastKeep 足够大使策略2跳过，策略3无保护直接触发

    @Test
    void testStrategy3_LargeMessageOffloadNoProtection() throws Exception {
        String strategyName = "LARGE_MESSAGE_OFFLOAD";
        Path dir = getOutputDir(strategyName);

        // lastKeep=10: 所有消息都在保护区 → 策略2跳过 → 策略3触发
        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(10)
                .tokenRatio(0.3)
                .maxToken(4096)
                .largePayloadThreshold(200)
                .minConsecutiveToolMessages(100)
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

        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 4: PREVIOUS_ROUND_CONVERSATION_SUMMARY ==========
    // 无工具、无大消息 → 策略1-3全部跳过 → 策略4 摘要历史对话
    // 注意：sequential agent.call() 模式下此策略难以自动触发，
    // 手动调用 compressIfNeeded() 确保产生压缩数据

    @Test
    void testStrategy4_PreviousRoundConversationSummary() throws Exception {
        String strategyName = "PREVIOUS_ROUND_CONVERSATION_SUMMARY";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(2)
                .tokenRatio(0.2)
                .maxToken(2048)
                .largePayloadThreshold(99999)
                .minConsecutiveToolMessages(100)
                .minCompressionTokenThreshold(200)
                .build();

        Object[] pair4 = buildAgentWithMemory(config, false,
                "你是一个有帮助的助手。请用中文回答，每次回答至少写150字，内容要详尽。");
        ReActAgent agent = (ReActAgent) pair4[0];
        AutoContextMemory memory4 = (AutoContextMemory) pair4[1];

        String[] messages = {
                "请详细介绍Java编程语言的历史、特点和主要应用领域。",
                "请详细介绍Python编程语言，包括它的设计哲学、语法特点和主要用途。",
                "请详细介绍JavaScript的发展历史，它在Web开发中的作用，以及前端框架的演进。",
                "请详细介绍Go语言的设计目标、并发模型和适用场景。",
                "请详细介绍Rust语言的内存安全机制、所有权系统和性能特点。",
                "请详细介绍C++的发展历程、标准演进和它在系统编程中的地位。",
                "请详细介绍Swift语言，包括它如何取代Objective-C以及主要特性。",
                "请详细介绍Kotlin语言，包括它与Java的关系和在Android开发中的应用。",
                "请详细介绍TypeScript相比JavaScript的优势和主要特性。",
                "请详细介绍Scala语言，包括它的函数式编程特性和在大数据领域的应用。"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        // 手动触发压缩：确保产生压缩数据
        memory4.compressIfNeeded();

        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 5: CURRENT_ROUND_LARGE_MESSAGE_SUMMARY ==========
    // 当前轮次中有大消息（> largePayloadThreshold）但不是最后一条 → 策略5 触发

    @Test
    void testStrategy5_CurrentRoundLargeMessageSummary() throws Exception {
        String strategyName = "CURRENT_ROUND_LARGE_MESSAGE_SUMMARY";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(4)
                .lastKeep(2)
                .tokenRatio(0.3)
                .maxToken(4096)
                .largePayloadThreshold(300)
                .minConsecutiveToolMessages(100)
                .build();

        ReActAgent agent = buildAgent(config, false);

        // 3 条短消息 + 1 条要求长回复 + 1 条短消息
        // 当前轮有大消息但不是最后一条 → 策略5 触发
        String[] messages = {
                "你好，请问你是谁？",
                "你能做什么？",
                "简单介绍一下人工智能。",
                "请详细分析人工智能的各个分支，包括机器学习、深度学习、自然语言处理、计算机视觉、强化学习，以及在医疗、金融、交通等领域的应用，至少800字。",
                "谢谢你的介绍。"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 6: CURRENT_ROUND_MESSAGE_COMPRESS ==========
    // 无工具、无大消息、前5策略全部跳过 → 策略6 压缩当前轮
    //
    // 关键问题：compressIfNeeded() 在 PreReasoning 钩子中调用（LLM调用前），
    // 此时最新 USER 消息总是最后一条 → userIndex == size-1 → 策略6直接跳过。
    //
    // 解决方案：发送完所有消息后，手动调用 memory.compressIfNeeded()，
    // 此时 working memory 最后一条是 ASSISTANT 回复，USER 不在末尾，策略6可以检测到。

    @Test
    void testStrategy6_CurrentRoundMessageCompress() throws Exception {
        String strategyName = "CURRENT_ROUND_MESSAGE_COMPRESS";
        Path dir = getOutputDir(strategyName);

        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(2)
                .tokenRatio(0.2)
                .maxToken(2048)
                .largePayloadThreshold(99999)
                .minConsecutiveToolMessages(100)
                .minCompressionTokenThreshold(200)
                .build();

        // 使用鼓励详细回答的系统提示
        Object[] pair = buildAgentWithMemory(config, false,
                "你是一个有帮助的助手。请用中文回答，每次回答至少写100字，内容要详尽。");
        ReActAgent agent = (ReActAgent) pair[0];
        AutoContextMemory memory = (AutoContextMemory) pair[1];

        // 10 条短消息 → 前5策略全部跳过 → 策略6 压缩当前轮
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

        // 手动触发压缩：此时最后一条是 ASSISTANT 回复，不是 USER
        // 策略6 可以看到 last USER 之后的消息
        memory.compressIfNeeded();

        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")));
    }
}
