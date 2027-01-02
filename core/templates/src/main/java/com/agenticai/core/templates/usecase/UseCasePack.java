package com.agenticai.core.templates.usecase;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * One ready-made use case: the agents, sample documents, workflow graph and sample inputs it
 * installs. Read from {@code classpath:use-cases/<id>.json}. In the graph, {@code "@agent:<ref>@"}
 * and {@code "@knowledge@"} stand for the ids created at install time.
 */
public record UseCasePack(
        String id,
        String title,
        String summary,
        String disclaimer,
        Knowledge knowledge,
        List<PackAgent> agents,
        PackWorkflow workflow,
        List<Sample> samples) {

    public record Knowledge(String name, List<Document> documents) {}

    public record Document(String filename, String content) {}

    public record PackAgent(
            String ref, String name, String systemPrompt, Double temperature, int maxTokens) {}

    public record PackWorkflow(String name, String description, JsonNode nodes, JsonNode edges) {}

    public record Sample(String id, String label, String input) {}
}
