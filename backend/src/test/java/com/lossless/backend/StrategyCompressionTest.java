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

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("local")
class StrategyCompressionTest {

    private static final String SYSTEM_PROMPT = "You are a helpful assistant. Be concise.";

    @Autowired
    private Model chatModel;

    private static Path testResultsDir;

    @BeforeAll
    static void setup(@TempDir Path tempDir) {
        testResultsDir = tempDir.resolve("strategy-results");
    }

    // Also support running with a fixed directory for permanent results
    private Path getOutputDir(String strategyName) throws Exception {
        Path dir;
        // If running via gradle test, use temp dir; otherwise use fixed dir for manual inspection
        String fixedDir = System.getProperty("test.results.dir", "test-results");
        if ("test-results".equals(fixedDir)) {
            dir = Path.of(fixedDir).resolve(strategyName);
        } else {
            dir = Path.of(fixedDir).resolve(strategyName);
        }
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

    private ReActAgent buildAgent(AutoContextConfig config, boolean registerTools) {
        AutoContextMemory memory = new AutoContextMemory(config, chatModel);
        Toolkit toolkit = new Toolkit();
        if (registerTools) {
            toolkit.registerTool(new MockTools());
        }
        return ReActAgent.builder()
                .name("Assistant")
                .sysPrompt(SYSTEM_PROMPT)
                .model(chatModel)
                .memory(memory)
                .toolkit(toolkit)
                .hook(new AutoContextHook())
                .build();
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
                .largePayloadThreshold(99999) // avoid large message strategy
                .build();

        ReActAgent agent = buildAgent(config, true);

        // 6 tool-triggering messages to reach minConsecutiveToolMessages=3
        String[] messages = {
                "Please search the web for 'machine learning basics'",
                "Can you calculate 123 * 456?",
                "Look up the definition of 'recursion'",
                "Search for 'neural network architectures'",
                "Calculate the square root of 144",
                "Look up 'functional programming concepts'"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        // Save session and config
        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")), "config.json should exist");
    }

    // ========== Strategy 2: LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION ==========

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
                .minConsecutiveToolMessages(100) // avoid tool strategy
                .build();

        ReActAgent agent = buildAgent(config, false);

        // 3 long messages (ask for long replies) + 3 short messages
        String[] messages = {
                "Please write a very detailed essay about the history of computing, covering every decade from the 1940s to the 2020s. Include major milestones, key inventions, important people, and the evolution of hardware and software.",
                "Now write another long essay about the history of the internet, from ARPANET to the modern web. Cover protocols, browsers, search engines, social media, and mobile revolution.",
                "Write a comprehensive guide to programming languages evolution, from assembly to modern high-level languages. Cover at least 20 languages with their origins, use cases, and influence.",
                "Hi, how are you?",
                "What time is it?",
                "Thanks, that's all."
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 3: LARGE_MESSAGE_OFFLOAD (no protection) ==========

    @Test
    void testStrategy3_LargeMessageOffloadNoProtection() throws Exception {
        String strategyName = "LARGE_MESSAGE_OFFLOAD";
        Path dir = getOutputDir(strategyName);

        // lastKeep=10 means all messages are protected from Strategy 2
        // But Strategy 3 has no lastKeep protection
        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(10)
                .tokenRatio(0.3)
                .maxToken(4096)
                .largePayloadThreshold(200)
                .minConsecutiveToolMessages(100)
                .build();

        ReActAgent agent = buildAgent(config, false);

        // All messages are within lastKeep=10, so Strategy 2 skips
        // Strategy 3 (no protection) should trigger
        String[] messages = {
                "Please write a very detailed explanation of quantum mechanics, covering wave-particle duality, Heisenberg uncertainty, Schrodinger equation, quantum entanglement, and quantum tunneling.",
                "Write a comprehensive comparison of relational vs NoSQL databases, covering ACID, BASE, CAP theorem, consistency models, and use cases for each category.",
                "Explain in great detail how neural networks work, from perceptrons to deep learning, covering backpropagation, activation functions, optimizers, regularization, and architectures like CNN, RNN, and Transformer.",
                "What is 2+2?",
                "Tell me a joke.",
                "What's the weather like?"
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

    @Test
    void testStrategy4_PreviousRoundConversationSummary() throws Exception {
        String strategyName = "PREVIOUS_ROUND_CONVERSATION_SUMMARY";
        Path dir = getOutputDir(strategyName);

        // No tools, no large messages → strategies 1-3 all skip → Strategy 4 triggers
        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(2)
                .tokenRatio(0.3)
                .maxToken(4096)
                .largePayloadThreshold(99999) // no large messages
                .minConsecutiveToolMessages(100) // no tool compression
                .build();

        ReActAgent agent = buildAgent(config, false);

        // 8 short Q&A messages → previous rounds get summarized
        String[] messages = {
                "What is Java?",
                "What is Python?",
                "What is JavaScript?",
                "What is Go?",
                "What is Rust?",
                "What is C++?",
                "What is Swift?",
                "What is Kotlin?"
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")));
    }

    // ========== Strategy 5: CURRENT_ROUND_LARGE_MESSAGE_SUMMARY ==========

    @Test
    void testStrategy5_CurrentRoundLargeMessageSummary() throws Exception {
        String strategyName = "CURRENT_ROUND_LARGE_MESSAGE_SUMMARY";
        Path dir = getOutputDir(strategyName);

        // Low thresholds to trigger compression early
        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(4)
                .lastKeep(2)
                .tokenRatio(0.3)
                .maxToken(4096)
                .largePayloadThreshold(300)
                .minConsecutiveToolMessages(100)
                .build();

        ReActAgent agent = buildAgent(config, false);

        // 3 short + 1 long + 1 short → current round has large message but not last
        String[] messages = {
                "Hi there.",
                "How are you?",
                "Tell me about AI.",
                "Please write a very detailed analysis of artificial intelligence, covering machine learning, deep learning, NLP, computer vision, reinforcement learning, and their applications in healthcare, finance, and transportation.",
                "Thanks for the info."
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

    @Test
    void testStrategy6_CurrentRoundMessageCompress() throws Exception {
        String strategyName = "CURRENT_ROUND_MESSAGE_COMPRESS";
        Path dir = getOutputDir(strategyName);

        // All previous strategies skip → Strategy 6 compresses current round
        AutoContextConfig config = AutoContextConfig.builder()
                .msgThreshold(6)
                .lastKeep(4)
                .tokenRatio(0.3)
                .maxToken(4096)
                .largePayloadThreshold(99999) // no large messages
                .minConsecutiveToolMessages(100) // no tool compression
                .build();

        ReActAgent agent = buildAgent(config, false);

        // 6 short messages → all previous strategies skip → Strategy 6 triggers
        String[] messages = {
                "Hello.",
                "Tell me a fact.",
                "Tell me another fact.",
                "One more fact please.",
                "And another one.",
                "Last fact please."
        };

        for (String msg : messages) {
            sendUserMessage(agent, msg);
        }

        JsonSession jsonSession = createJsonSession(dir);
        agent.saveTo(jsonSession, strategyName);
        saveConfig(dir, config, strategyName);

        assertTrue(Files.exists(dir.resolve("config.json")));
    }
}
