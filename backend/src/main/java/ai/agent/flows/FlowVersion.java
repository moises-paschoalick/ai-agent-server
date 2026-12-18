package ai.agent.flows;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** A published version: never changes once created. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record FlowVersion(int version, FlowGraph graph, long publishedAt) {}
