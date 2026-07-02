package com.ecommerce.service;

import com.ecommerce.model.AgentToolDescriptor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class LocalRecommendationToolRegistry implements AgentToolRegistry {

    @Override
    public List<AgentToolDescriptor> listTools() {
        return List.of(
                tool("get_user_memory", "Load the lightweight user profile memory snapshot.", "userId"),
                tool("retrieve_relevant_memory", "Retrieve task-relevant episodic and semantic memory for the current user request.", "userId", "query"),
                tool("search_products", "Search the product catalog with category, price, brand, and limit filters.", "category", "priceMin", "priceMax", "preferredBrand", "limit"),
                tool("retrieve_knowledge_context", "Run RAG retrieval over product specs, review summaries, buying guides, and FAQ knowledge.", "query", "topK"),
                tool("compare_products", "Compare known products by IDs and summarize major tradeoffs.", "productIds"),
                tool("save_user_feedback", "Persist click, like, or dislike feedback and update memory.", "userId", "requestId", "productId", "feedbackType"),
                tool("list_available_tools", "List local and MCP tools available to the agent layer.")
        );
    }

    private AgentToolDescriptor tool(String name, String description, String... inputHints) {
        return AgentToolDescriptor.builder()
                .name(name)
                .description(description)
                .provider("local")
                .transport("spring-ai-tool")
                .enabled(true)
                .inputHints(List.of(inputHints))
                .build();
    }
}
