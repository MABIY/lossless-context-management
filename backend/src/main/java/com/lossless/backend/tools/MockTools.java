package com.lossless.backend.tools;

import io.agentscope.core.tool.Tool;

public class MockTools {

    @Tool(name = "mock_search", description = "Search the web for information")
    public String mock_search(String query) {
        return "Search results for '" + query + "': Found 3 relevant articles. "
                + "Article 1: Introduction to the topic with key concepts explained. "
                + "Article 2: Advanced techniques and best practices for implementation. "
                + "Article 3: Case studies showing real-world applications and outcomes.";
    }

    @Tool(name = "mock_calculate", description = "Perform a mathematical calculation")
    public String mock_calculate(String expression) {
        return "Calculation result for '" + expression + "': The answer is 42. "
                + "Steps: parse expression, evaluate terms, apply order of operations.";
    }

    @Tool(name = "mock_lookup", description = "Look up a definition or reference")
    public String mock_lookup(String term) {
        return "Definition of '" + term + "': A concept widely used in computer science. "
                + "Key properties: composability, referential transparency, type safety. "
                + "Related terms: monad, functor, applicative.";
    }
}
