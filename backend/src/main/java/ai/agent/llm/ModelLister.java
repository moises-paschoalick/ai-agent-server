package ai.agent.llm;

import java.util.List;

/**
 * Lists the models a provider publishes (its own {@code /models} API). Throws on any failure;
 * {@link ModelDiscovery} turns failures into the provider's declared models.
 */
@FunctionalInterface
public interface ModelLister {

    List<DiscoveredModel> listModels();
}
