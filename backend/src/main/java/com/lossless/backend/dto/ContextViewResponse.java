package com.lossless.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContextViewResponse {
    private List<MessageView> workingMemory;
    private List<MessageView> originalMemory;
    private List<CompressionEventView> compressionEvents;
    private Map<String, List<MessageView>> offloadContext;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MessageView {
        private String role;
        private String content;
        private String name;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompressionEventView {
        private String strategy;
        private String timestamp;
        private int compressedMessageCount;
        private int compressInputToken;
        private int compressOutputToken;
    }
}
