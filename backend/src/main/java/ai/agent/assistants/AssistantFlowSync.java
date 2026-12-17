package ai.agent.assistants;

import ai.agent.tools.FlowToolListener;
import ai.agent.tools.ToolDefinition;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Keeps the function of a flow equal in every assistant that declares it: a new definition replaces the copy (in the
 * same place of the list, renamed when the flow's tool was renamed, without a duplicate), and a removed flow leaves
 * the assistants' tools.
 */
@Component
public class AssistantFlowSync implements FlowToolListener {

    private final AssistantRepository repository;

    public AssistantFlowSync(AssistantRepository repository) {
        this.repository = repository;
    }

    @Override
    public void toolChanged(String previousName, ToolDefinition tool) {
        String previous = previousName == null ? tool.name() : previousName;
        for (Assistant assistant : repository.findAll()) {
            List<AssistantTool> tools = new ArrayList<>();
            boolean replaced = false;
            for (AssistantTool t : assistant.tools()) {
                String name = t.function().name();
                if (!name.equals(previous) && !name.equals(tool.name())) {
                    tools.add(t);
                } else if (!replaced) {
                    tools.add(AssistantTool.function(tool.name(), tool.description(), tool.parameters(), t.function().strict()));
                    replaced = true;
                }
            }
            if (replaced && !tools.equals(assistant.tools())) {
                repository.save(withTools(assistant, tools));
            }
        }
    }

    @Override
    public void toolRemoved(String name) {
        for (Assistant assistant : repository.findAll()) {
            List<AssistantTool> tools = assistant.tools().stream().filter(t -> !Objects.equals(t.function().name(), name)).toList();
            if (tools.size() != assistant.tools().size()) {
                repository.save(withTools(assistant, tools));
            }
        }
    }

    private static Assistant withTools(Assistant a, List<AssistantTool> tools) {
        return new Assistant(a.id(), a.createdAt(), a.name(), a.description(), a.model(), a.instructions(), tools, a.metadata(),
                a.temperature(), a.topP(), a.responseFormat(), a.parallelToolCalls());
    }
}
