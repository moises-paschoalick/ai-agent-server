package ai.agent.tools;

import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import dev.langchain4j.agent.tool.ToolSpecification;
import ai.agent.tools.internal.InternalToolExecutor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Catalog rules: unique names across dynamic, system and internal tools (internal names are reserved
 * even while the tool is off); system and active internal tools are read-only.
 */
@Service
public class ToolService {

    private final ToolRepository repository;
    private final SystemToolExecutor systemTools;
    private final InternalToolExecutor internalTools;
    private final FlowCatalog flows;

    @Autowired
    public ToolService(ToolRepository repository, SystemToolExecutor systemTools, InternalToolExecutor internalTools,
                       FlowCatalog flows) {
        this.repository = repository;
        this.systemTools = systemTools;
        this.internalTools = internalTools;
        this.flows = flows;
    }

    /** Without flows (tests). */
    public ToolService(ToolRepository repository, SystemToolExecutor systemTools, InternalToolExecutor internalTools) {
        this(repository, systemTools, internalTools, FlowCatalog.none());
    }

    /** Without internal tools nor flows (tests). */
    public ToolService(ToolRepository repository, SystemToolExecutor systemTools) {
        this(repository, systemTools, InternalToolExecutor.none());
    }

    public List<ToolView> list() {
        List<ToolView> views = new ArrayList<>();
        repository.findAll().forEach(t -> views.add(ToolView.of(t, ToolKind.DYNAMIC)));
        systemTools.definitions().forEach(t -> views.add(ToolView.of(t, ToolKind.SYSTEM)));
        internalTools.definitions().forEach(t -> views.add(ToolView.of(t, ToolKind.INTERNAL)));
        flows.published().forEach(f -> views.add(ToolView.of(f)));
        return views;
    }

    public ToolView get(String name) {
        var flow = flows.find(name);
        if (flow.isPresent()) {
            return ToolView.of(flow.get());
        }
        var internal = internalTools.definitions().stream().filter(t -> t.name().equals(name)).findFirst();
        if (internal.isPresent()) {
            return ToolView.of(internal.get(), ToolKind.INTERNAL);
        }
        return systemTools.definitions().stream()
                .filter(t -> t.name().equals(name))
                .findFirst()
                .map(t -> ToolView.of(t, ToolKind.SYSTEM))
                .orElseGet(() -> repository.find(name)
                        .map(t -> ToolView.of(t, ToolKind.DYNAMIC))
                        .orElseThrow(() -> notFound(name)));
    }

    public ToolView create(ToolDefinition.Request request) {
        String name = request.name();
        SchemaValidator.validateName(name);
        if (systemTools.isSystem(name) || internalTools.isReserved(name) || repository.find(name).isPresent()
                || flows.find(name).isPresent()) {
            throw new ConflictException("A tool named '" + name + "' already exists.");
        }
        ToolDefinition tool = validated(request.toDefinition(name));
        repository.save(tool);
        return ToolView.of(tool, ToolKind.DYNAMIC);
    }

    public ToolView update(String name, ToolDefinition.Request request) {
        rejectSystem(name);
        repository.find(name).orElseThrow(() -> notFound(name));
        if (request.name() != null && !request.name().equals(name)) {
            throw new ValidationException("Tool name in the body ('" + request.name() + "') must match the URL ('" + name + "').");
        }
        ToolDefinition tool = validated(request.toDefinition(name));
        repository.save(tool);
        return ToolView.of(tool, ToolKind.DYNAMIC);
    }

    public void delete(String name) {
        rejectSystem(name);
        if (!repository.delete(name)) {
            throw notFound(name);
        }
    }

    /** Dynamic (client-executed) tools only, converted for LangChain4j. */
    public List<ToolSpecification> dynamicSpecifications() {
        return repository.findAll().stream().map(SchemaConverter::toSpecification).toList();
    }

    /** Every tool the model may call, converted for LangChain4j. */
    public List<ToolSpecification> specifications() {
        return Stream.concat(repository.findAll().stream(), systemTools.definitions().stream())
                .map(SchemaConverter::toSpecification)
                .toList();
    }

    private static ToolDefinition validated(ToolDefinition tool) {
        SchemaValidator.validateParameters(tool.parameters());
        return tool;
    }

    private void rejectSystem(String name) {
        if (systemTools.isSystem(name)) {
            throw new ConflictException("System tool '" + name + "' cannot be changed or removed.");
        }
        if (internalTools.isInternal(name)) {
            throw new ConflictException("Internal tool '" + name + "' cannot be changed or removed.");
        }
        flows.find(name).ifPresent(f -> {
            throw new ConflictException("'" + name + "' is the tool of flow " + f.flowId()
                    + ": edit or unpublish it in /flows.");
        });
    }

    private static NotFoundException notFound(String name) {
        return new NotFoundException("No tool found with name '" + name + "'.");
    }
}
