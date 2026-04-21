package com.lossless.backend.service;

import com.lossless.backend.config.AgentScopeConfig;
import io.agentscope.core.state.StateModule;
import io.agentscope.core.session.JsonSession;
import io.agentscope.core.session.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class SessionManager {

    private static final Logger log = LoggerFactory.getLogger(SessionManager.class);

    private final AgentScopeConfig config;
    private Session session;

    public SessionManager(AgentScopeConfig config) {
        this.config = config;
    }

    @PostConstruct
    public void init() {
        Path sessionDir = Path.of(config.getSession().getDir());
        try {
            Files.createDirectories(sessionDir);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create session directory: " + sessionDir, e);
        }
        this.session = new JsonSession(sessionDir);
        log.info("Session persistence initialized at: {}", sessionDir.toAbsolutePath());
    }

    @PreDestroy
    public void destroy() {
        if (session != null) {
            session.close();
        }
    }

    public void save(String sessionId, StateModule stateModule) {
        stateModule.saveTo(session, sessionId);
    }

    public boolean loadIfExists(String sessionId, StateModule stateModule) {
        return stateModule.loadIfExists(session, sessionId);
    }

    public boolean exists(String sessionId) {
        return session.listSessionKeys().stream()
                .anyMatch(key -> key.toIdentifier().equals(sessionId));
    }

    public void delete(String sessionId) {
        session.listSessionKeys().stream()
                .filter(key -> key.toIdentifier().equals(sessionId))
                .findFirst()
                .ifPresent(session::delete);
    }

    public Set<String> listSessionIds() {
        return session.listSessionKeys().stream()
                .map(key -> key.toIdentifier())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
