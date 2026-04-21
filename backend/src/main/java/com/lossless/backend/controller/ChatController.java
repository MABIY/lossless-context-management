package com.lossless.backend.controller;

import com.lossless.backend.dto.ChatRequest;
import com.lossless.backend.dto.ChatResponse;
import com.lossless.backend.dto.ContextViewResponse;
import com.lossless.backend.dto.SessionResponse;
import com.lossless.backend.service.ChatService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/sessions")
    public ResponseEntity<SessionResponse> createSession() {
        return ResponseEntity.ok(chatService.createSession());
    }

    @GetMapping("/sessions")
    public ResponseEntity<List<SessionResponse>> listSessions() {
        return ResponseEntity.ok(chatService.listSessions());
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(@PathVariable String sessionId) {
        chatService.deleteSession(sessionId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chat(@RequestBody ChatRequest request) {
        ChatResponse response = chatService.chat(request.getSessionId(), request.getMessage());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/context/{sessionId}")
    public ResponseEntity<ContextViewResponse> getContext(@PathVariable String sessionId) {
        return ResponseEntity.ok(chatService.getContext(sessionId));
    }

    @PostMapping("/context/{sessionId}/compress")
    public ResponseEntity<Map<String, Object>> compress(@PathVariable String sessionId) {
        boolean compressed = chatService.compress(sessionId);
        return ResponseEntity.ok(Map.of(
                "compressed", compressed,
                "message", compressed ? "Compression completed" : "Compression not needed (thresholds not reached)"
        ));
    }

    @GetMapping("/demo/strategies")
    public ResponseEntity<List<Map<String, Object>>> listDemoStrategies() {
        return ResponseEntity.ok(chatService.listDemoStrategies());
    }

    @GetMapping("/demo/{strategyName}")
    public ResponseEntity<ContextViewResponse> getDemoContext(@PathVariable String strategyName) {
        return ResponseEntity.ok(chatService.getDemoContext(strategyName));
    }

    @GetMapping("/demo/{strategyName}/config")
    public ResponseEntity<Map<String, Object>> getDemoConfig(@PathVariable String strategyName) {
        return ResponseEntity.ok(chatService.getDemoConfig(strategyName));
    }
}
