package com.lossless.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lossless.backend.dto.ChatResponse;
import com.lossless.backend.dto.ContextViewResponse;
import com.lossless.backend.dto.SessionResponse;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.memory.autocontext.AutoContextConfig;
import io.agentscope.core.memory.autocontext.AutoContextHook;
import io.agentscope.core.memory.autocontext.AutoContextMemory;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.model.Model;
import io.agentscope.core.tool.Toolkit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import io.agentscope.core.session.JsonSession;
import io.agentscope.core.session.Session;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final String SYSTEM_PROMPT = "You are a helpful assistant. Be concise in your responses.";

    private final Model chatModel;
    private final AutoContextConfig autoContextConfig;
    private final SessionManager sessionManager;

    /** Per-session state: agent + memory */
    private final ConcurrentHashMap<String, AgentSession> sessions = new ConcurrentHashMap<>();

    public ChatService(Model chatModel, AutoContextConfig autoContextConfig, SessionManager sessionManager,
                       @Value("${agentscope.demo.dir:./test-results}") String demoDirPath) {
        this.chatModel = chatModel;
        this.autoContextConfig = autoContextConfig;
        this.sessionManager = sessionManager;
        this.demoDir = Path.of(demoDirPath);
    }

    /**
     * Create a new chat session.
     */
    public SessionResponse createSession() {
        String sessionId = UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        AutoContextMemory memory = new AutoContextMemory(autoContextConfig, chatModel);

        ReActAgent agent = ReActAgent.builder()
                .name("Assistant")
                .sysPrompt(SYSTEM_PROMPT)
                .model(chatModel)
                .memory(memory)
                .toolkit(new Toolkit())
                .hook(new AutoContextHook())
                .build();

        sessions.put(sessionId, new AgentSession(agent, memory));
        log.info("Created new session: {}", sessionId);

        return SessionResponse.builder()
                .sessionId(sessionId)
                .messageCount(0)
                .build();
    }

    /**
     * List all sessions (both in-memory and persisted).
     */
    public List<SessionResponse> listSessions() {
        Set<String> allIds = new LinkedHashSet<>();
        allIds.addAll(sessions.keySet());
        allIds.addAll(sessionManager.listSessionIds());

        List<SessionResponse> result = new ArrayList<>();
        for (String id : allIds) {
            AgentSession agentSession = sessions.get(id);
            int messageCount = (agentSession != null) ? agentSession.memory().getOriginalMemoryMsgs().size() : 0;
            result.add(SessionResponse.builder()
                    .sessionId(id)
                    .messageCount(messageCount)
                    .build());
        }
        return result;
    }

    /**
     * Delete a session.
     */
    public void deleteSession(String sessionId) {
        sessions.remove(sessionId);
        sessionManager.delete(sessionId);
        log.info("Deleted session: {}", sessionId);
    }

    /**
     * Send a message and get a reply.
     */
    public ChatResponse chat(String sessionId, String message) {
        AgentSession agentSession = getOrCreateSession(sessionId);

        Msg userMsg = Msg.builder()
                .name("user")
                .role(MsgRole.USER)
                .textContent(message)
                .build();

        int msgCountBefore = agentSession.memory().getMessages().size();

        Msg reply = agentSession.agent().call(List.of(userMsg)).block();

        int msgCountAfter = agentSession.memory().getMessages().size();
        boolean compressed = msgCountAfter < (msgCountBefore + 2);

        // Persist after each chat
        sessionManager.save(sessionId, agentSession.agent());

        String replyText = (reply != null) ? reply.getTextContent() : "No response";
        int originalCount = agentSession.memory().getOriginalMemoryMsgs().size();

        return ChatResponse.builder()
                .reply(replyText)
                .messageCount(originalCount)
                .compressed(compressed)
                .build();
    }

    /**
     * Get the context view for a session.
     */
    public ContextViewResponse getContext(String sessionId) {
        AgentSession agentSession = getOrCreateSession(sessionId);
        AutoContextMemory memory = agentSession.memory();

        List<ContextViewResponse.MessageView> workingMemory = toMessageViews(memory.getMessages());
        List<ContextViewResponse.MessageView> originalMemory = toMessageViews(memory.getOriginalMemoryMsgs());

        List<ContextViewResponse.CompressionEventView> compressionEvents = memory.getCompressionEvents().stream()
                .map(evt -> ContextViewResponse.CompressionEventView.builder()
                        .strategy(evt.getEventType() != null ? evt.getEventType() : "unknown")
                        .timestamp(String.valueOf(evt.getTimestamp()))
                        .compressedMessageCount(evt.getCompressedMessageCount())
                        .compressInputToken(evt.getCompressInputToken())
                        .compressOutputToken(evt.getCompressOutputToken())
                        .build())
                .toList();

        Map<String, List<ContextViewResponse.MessageView>> offloadContext = new LinkedHashMap<>();
        memory.getOffloadContext().forEach((uuid, msgs) ->
                offloadContext.put(uuid, toMessageViews(msgs)));

        return ContextViewResponse.builder()
                .workingMemory(workingMemory)
                .originalMemory(originalMemory)
                .compressionEvents(compressionEvents)
                .offloadContext(offloadContext)
                .build();
    }

    /**
     * Manually trigger compression for a session.
     */
    public boolean compress(String sessionId) {
        AgentSession agentSession = getOrCreateSession(sessionId);
        boolean compressed = agentSession.memory().compressIfNeeded();
        if (compressed) {
            sessionManager.save(sessionId, agentSession.agent());
        }
        return compressed;
    }

    private AgentSession getOrCreateSession(String sessionId) {
        return sessions.computeIfAbsent(sessionId, id -> {
            log.info("Restoring session from storage: {}", id);
            AutoContextMemory memory = new AutoContextMemory(autoContextConfig, chatModel);

            ReActAgent agent = ReActAgent.builder()
                    .name("Assistant")
                    .sysPrompt(SYSTEM_PROMPT)
                    .model(chatModel)
                    .memory(memory)
                    .toolkit(new Toolkit())
                    .hook(new AutoContextHook())
                    .build();

            boolean loaded = sessionManager.loadIfExists(id, agent);
            if (loaded) {
                log.info("Successfully restored session: {}", id);
            } else {
                log.warn("No persisted state found for session: {}, starting fresh", id);
            }

            return new AgentSession(agent, memory);
        });
    }

    private List<ContextViewResponse.MessageView> toMessageViews(List<Msg> msgs) {
        return msgs.stream()
                .map(msg -> ContextViewResponse.MessageView.builder()
                        .role(msg.getRole() != null ? msg.getRole().name() : "unknown")
                        .content(extractContent(msg))
                        .name(msg.getName() != null ? msg.getName() : "")
                        .build())
                .toList();
    }

    /**
     * Extract readable content from a Msg, including tool_use and tool_result blocks.
     */
    private String extractContent(Msg msg) {
        String text = msg.getTextContent();
        if (text != null && !text.isEmpty()) {
            return text;
        }
        // Fallback: build content from all content blocks
        StringBuilder sb = new StringBuilder();
        List<ContentBlock> contentBlocks = msg.getContent();
        if (contentBlocks != null) {
            for (ContentBlock block : contentBlocks) {
                if (block instanceof ToolUseBlock toolUse) {
                    sb.append("[Tool Call: ").append(toolUse.getName());
                    if (toolUse.getInput() != null && !toolUse.getInput().toString().equals("{}")) {
                        sb.append(" | input: ").append(toolUse.getInput());
                    }
                    sb.append("]");
                } else if (block instanceof ToolResultBlock toolResult) {
                    sb.append("[Tool Result: ").append(toolResult.getName());
                    List<ContentBlock> outputs = toolResult.getOutput();
                    if (outputs != null) {
                        for (ContentBlock out : outputs) {
                            if (out instanceof TextBlock textBlock) {
                                sb.append(" | ").append(textBlock.getText());
                            }
                        }
                    }
                    sb.append("]");
                } else if (block instanceof TextBlock textBlock) {
                    sb.append(textBlock.getText());
                }
            }
        }
        return sb.toString();
    }

    /**
     * Holds a per-session agent and its memory reference.
     */
    // ========== Demo / Strategy Testing ==========

    private final Path demoDir;

    public Path getDemoDir() {
        // 1. 配置路径存在 → 直接用
        if (Files.isDirectory(demoDir)) return demoDir;
        // 2. 尝试 backend/ 下的相对路径
        Path backendDir = Path.of("test-results");
        if (Files.isDirectory(backendDir)) return backendDir;
        // 3. 尝试项目根目录下的 backend/test-results/
        Path projectRoot = Path.of("backend/test-results");
        if (Files.isDirectory(projectRoot)) return projectRoot;
        return demoDir; // 返回默认值，让后续逻辑报错
    }
    private static final String[] STRATEGY_NAMES = {
            "TOOL_INVOCATION_COMPRESS",
            "LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION",
            "LARGE_MESSAGE_OFFLOAD",
            "PREVIOUS_ROUND_CONVERSATION_SUMMARY",
            "CURRENT_ROUND_LARGE_MESSAGE_SUMMARY",
            "CURRENT_ROUND_MESSAGE_COMPRESS"
    };

    /**
     * List available demo strategies (those that have test results).
     */
    public List<Map<String, Object>> listDemoStrategies() {
        List<Map<String, Object>> strategies = new ArrayList<>();
        for (String name : STRATEGY_NAMES) {
            Path dir = getDemoDir().resolve(name);
            if (Files.exists(dir.resolve("config.json"))) {
                strategies.add(Map.of("name", name, "hasData", true));
            } else {
                strategies.add(Map.of("name", name, "hasData", false));
            }
        }
        return strategies;
    }

    /**
     * Load a demo strategy's config.
     */
    public Map<String, Object> getDemoConfig(String strategyName) {
        Path configPath = getDemoDir().resolve(strategyName).resolve("config.json");
        if (!Files.exists(configPath)) {
            throw new RuntimeException("Strategy not found: " + strategyName);
        }
        try {
            String configJson = Files.readString(configPath);
            ObjectMapper mapper = new ObjectMapper();
            return mapper.readValue(configJson, Map.class);
        } catch (Exception e) {
            throw new RuntimeException("Failed to read config for: " + strategyName, e);
        }
    }

    /**
     * Load a demo strategy's session with its test config and return the context view.
     */
    public ContextViewResponse getDemoContext(String strategyName) {
        Path dir = getDemoDir().resolve(strategyName);
        Path configPath = dir.resolve("config.json");

        if (!Files.exists(configPath)) {
            throw new RuntimeException("Strategy not found: " + strategyName);
        }

        try {
            // Read config
            String configJson = Files.readString(configPath);
            ObjectMapper mapper = new ObjectMapper();
            @SuppressWarnings("unchecked")
            Map<String, Object> configMap = mapper.readValue(configJson, Map.class);

            // Reconstruct AutoContextConfig with the test parameters
            AutoContextConfig autoCtxConfig = AutoContextConfig.builder()
                    .msgThreshold(((Number) configMap.get("msgThreshold")).intValue())
                    .lastKeep(((Number) configMap.get("lastKeep")).intValue())
                    .tokenRatio(((Number) configMap.get("tokenRatio")).doubleValue())
                    .maxToken(((Number) configMap.get("maxToken")).longValue())
                    .largePayloadThreshold(((Number) configMap.get("largePayloadThreshold")).longValue())
                    .minConsecutiveToolMessages(((Number) configMap.get("minConsecutiveToolMessages")).intValue())
                    .build();

            // Create memory and agent with the test config
            AutoContextMemory memory = new AutoContextMemory(autoCtxConfig, chatModel);

            ReActAgent agent = ReActAgent.builder()
                    .name("Assistant")
                    .sysPrompt(SYSTEM_PROMPT)
                    .model(chatModel)
                    .memory(memory)
                    .toolkit(new Toolkit())
                    .hook(new AutoContextHook())
                    .build();

            // Load the saved session state
            JsonSession jsonSession = new JsonSession(dir);
            boolean loaded = agent.loadIfExists(jsonSession, strategyName);

            if (!loaded) {
                log.warn("No session state found for strategy: {}", strategyName);
            }

            // Build and return context view
            return buildContextViewResponse(memory);

        } catch (Exception e) {
            throw new RuntimeException("Failed to load demo context for: " + strategyName, e);
        }
    }

    private ContextViewResponse buildContextViewResponse(AutoContextMemory memory) {
        List<ContextViewResponse.MessageView> workingMemory = toMessageViews(memory.getMessages());
        List<ContextViewResponse.MessageView> originalMemory = toMessageViews(memory.getOriginalMemoryMsgs());

        List<ContextViewResponse.CompressionEventView> compressionEvents = memory.getCompressionEvents().stream()
                .map(evt -> ContextViewResponse.CompressionEventView.builder()
                        .strategy(evt.getEventType() != null ? evt.getEventType() : "unknown")
                        .timestamp(String.valueOf(evt.getTimestamp()))
                        .compressedMessageCount(evt.getCompressedMessageCount())
                        .compressInputToken(evt.getCompressInputToken())
                        .compressOutputToken(evt.getCompressOutputToken())
                        .build())
                .toList();

        Map<String, List<ContextViewResponse.MessageView>> offloadContext = new LinkedHashMap<>();
        memory.getOffloadContext().forEach((uuid, msgs) ->
                offloadContext.put(uuid, toMessageViews(msgs)));

        return ContextViewResponse.builder()
                .workingMemory(workingMemory)
                .originalMemory(originalMemory)
                .compressionEvents(compressionEvents)
                .offloadContext(offloadContext)
                .build();
    }

    record AgentSession(ReActAgent agent, AutoContextMemory memory) {}
}
