package com.lossless.backend.config;

import io.agentscope.core.model.Model;
import io.agentscope.core.model.OpenAIChatModel;
import io.agentscope.core.model.DashScopeChatModel;
import io.agentscope.core.memory.autocontext.AutoContextConfig;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "agentscope")
public class AgentScopeConfig {

    private ModelConfig model = new ModelConfig();
    private MemoryConfig memory = new MemoryConfig();
    private SessionConfig session = new SessionConfig();

    @Data
    public static class ModelConfig {
        private String provider = "openai";
        private String apiKey;
        private String modelName = "gpt-4o";
        private String baseUrl;
    }

    @Data
    public static class MemoryConfig {
        private int msgThreshold = 10;
        private int lastKeep = 4;
        private double tokenRatio = 0.3;
        private long maxToken = 4096;
        private long largePayloadThreshold = 500;
    }

    @Data
    public static class SessionConfig {
        private String dir = "./sessions";
    }

    @Bean
    public Model chatModel() {
        if ("dashscope".equalsIgnoreCase(model.getProvider())) {
            DashScopeChatModel.Builder builder = DashScopeChatModel.builder()
                    .apiKey(model.getApiKey())
                    .modelName(model.getModelName());
            if (model.getBaseUrl() != null && !model.getBaseUrl().isBlank()) {
                builder.baseUrl(model.getBaseUrl());
            }
            return builder.build();
        } else {
            OpenAIChatModel.Builder builder = OpenAIChatModel.builder()
                    .apiKey(model.getApiKey())
                    .modelName(model.getModelName());
            if (model.getBaseUrl() != null && !model.getBaseUrl().isBlank()) {
                builder.baseUrl(model.getBaseUrl());
            }
            return builder.build();
        }
    }

    @Bean
    public AutoContextConfig autoContextConfig() {
        return AutoContextConfig.builder()
                .msgThreshold(memory.getMsgThreshold())
                .lastKeep(memory.getLastKeep())
                .tokenRatio(memory.getTokenRatio())
                .maxToken(memory.getMaxToken())
                .largePayloadThreshold(memory.largePayloadThreshold)
                .build();
    }
}
