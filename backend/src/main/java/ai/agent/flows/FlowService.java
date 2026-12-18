package ai.agent.flows;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.common.Ids;
import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.tools.FlowToolListener;
import ai.agent.tools.ToolRepository;
import ai.agent.tools.SystemToolExecutor;
import ai.agent.tools.internal.InternalToolExecutor;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Flows: the draft is edited and tested; publishing copies it to a new version, which answers the runs from the next
 * tool call on. A published tool name cannot be used by a dynamic, system or internal tool or another published flow.
 */
public class FlowService {

    private final FlowStore store;
    private final FlowExecutionStore executions;
    private final FlowGraphValidator validator;
    private final FlowExecutor executor;
    private final ToolRepository tools;
    private final SystemToolExecutor systemTools;
    private final InternalToolExecutor internalTools;
    private final AuditLog audit;
    private final Clock clock;
    private final FlowToolListener listener;

    public FlowService(FlowStore store, FlowExecutionStore executions, FlowGraphValidator validator, FlowExecutor executor,
                       ToolRepository tools, SystemToolExecutor systemTools, InternalToolExecutor internalTools, AuditLog audit,
                       Clock clock) {
        this(store, executions, validator, executor, tools, systemTools, internalTools, audit, clock, FlowToolListener.none());
    }

    public FlowService(FlowStore store, FlowExecutionStore executions, FlowGraphValidator validator, FlowExecutor executor,
                       ToolRepository tools, SystemToolExecutor systemTools, InternalToolExecutor internalTools, AuditLog audit,
                       Clock clock, FlowToolListener listener) {
        this.listener = listener;
        this.store = store;
        this.executions = executions;
        this.validator = validator;
        this.executor = executor;
        this.tools = tools;
        this.systemTools = systemTools;
        this.internalTools = internalTools;
        this.audit = audit;
        this.clock = clock;
    }

    public List<Flow> list() {
        return store.list();
    }

    public Flow get(String id) {
        return store.find(id).orElseThrow(() -> new NotFoundException("No flow found with id '" + id + "'."));
    }

    /** The published flow whose trigger has this tool name. */
    public Optional<Flow> published(String toolName) {
        return store.list().stream().filter(f -> toolName.equals(f.publishedToolName())).findFirst();
    }

    /**
     * The flow an assistant declares with this name: the published one with it, or else the unpublished flow whose
     * {@link Flow#toolName()} it is, the most recently updated first.
     */
    public Optional<Flow> declaredBy(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return published(name).or(() -> store.list().stream()
                .filter(f -> f.publishedToolName() == null && name.equals(f.toolName()))
                .max(java.util.Comparator.comparingLong(Flow::updatedAt)));
    }

    public List<Flow> published() {
        return store.list().stream().filter(f -> f.publishedToolName() != null).toList();
    }

    public synchronized Flow create(FlowViews.Request request) {
        FlowGraph draft = draft(request);
        refuseNameOfAnotherFlow(draft, null);
        long now = clock.instant().getEpochSecond();
        Flow flow = new Flow(Ids.newId("flow_"), name(request, draft), draft, List.of(), null, null, now, now);
        store.save(flow);
        record("flow_created", flow.id(), Map.of());
        toolChanged(null, flow);
        return flow;
    }

    public synchronized Flow update(String id, FlowViews.Request request) {
        Flow current = get(id);
        FlowGraph draft = draft(request);
        refuseNameOfAnotherFlow(draft, id);
        Flow flow = new Flow(id, name(request, draft), draft, current.versions(), current.publishedVersion(), current.lastTestArguments(),
                current.createdAt(), clock.instant().getEpochSecond());
        store.save(flow);
        record("flow_updated", id, Map.of());
        // A flow ever published keeps the trigger of a version; the draft's counts only before the first publication
        if (current.versions().isEmpty()) {
            toolChanged(current.toolName(), flow);
        }
        return flow;
    }

    public synchronized void delete(String id) {
        Flow current = get(id);
        executions.deleteFlow(id);
        store.delete(id);
        record("flow_deleted", id, Map.of());
        String name = current.toolName();
        if (name != null) {
            // Another flow with the same tool name keeps the declarations, with its definition
            declaredBy(name).ifPresentOrElse(other -> toolChanged(name, other), () -> listener.toolRemoved(name));
        }
    }

    public synchronized Flow publish(String id) {
        Flow current = get(id);
        validator.validateForPublish(current.draft());
        String name = current.draft().trigger().name();
        refuseTakenName(name, id);
        int version = current.lastVersion() + 1;
        long now = clock.instant().getEpochSecond();
        List<FlowVersion> versions = new ArrayList<>(current.versions());
        versions.add(new FlowVersion(version, current.draft(), now));
        Flow flow = new Flow(id, current.name(), current.draft(), versions, version, current.lastTestArguments(), current.createdAt(), now);
        store.save(flow);
        record("flow_published", id, Map.of("version", version));
        toolChanged(current.toolName(), flow);
        return flow;
    }

    public synchronized Flow unpublish(String id) {
        Flow current = get(id);
        Flow flow = new Flow(id, current.name(), current.draft(), current.versions(), null, current.lastTestArguments(),
                current.createdAt(), clock.instant().getEpochSecond());
        store.save(flow);
        record("flow_unpublished", id, Map.of());
        return flow;
    }

    /**
     * Tells the listener, only when this flow is the one assistants get for the name (design D3): a draft named like a
     * published flow changes nothing, and a name still taken by another flow is not renamed away from it.
     */
    private void toolChanged(String previousName, Flow flow) {
        FlowGraph.Trigger trigger = flow.toolTrigger();
        if (trigger == null || trigger.name() == null || trigger.name().isBlank()
                || !declaredBy(trigger.name()).map(Flow::id).filter(flow.id()::equals).isPresent()) {
            return;
        }
        String previous = previousName != null && !previousName.equals(trigger.name())
                && declaredBy(previousName).filter(f -> !f.id().equals(flow.id())).isEmpty() ? previousName : trigger.name();
        listener.toolChanged(previous, FlowToolExecutor.definition(trigger));
    }

    /** Runs the draft, outside any thread or run; the arguments stay saved for the next test. */
    public FlowExecution test(String id, JsonNode arguments) {
        Flow flow = get(id);
        validator.validate(flow.draft());
        JsonNode args = arguments == null || arguments.isNull() ? flow.lastTestArguments() : arguments;
        FlowRun run = executor.execute(flow.draft(), args, () -> false, text -> text);
        FlowExecution execution = record(flow.id(), null, null, null, null, run);
        synchronized (this) {
            store.find(id).ifPresent(f -> store.save(new Flow(f.id(), f.name(), f.draft(), f.versions(), f.publishedVersion(), args,
                    f.createdAt(), f.updatedAt())));
        }
        return execution;
    }

    /** Stores the execution of a run (or of a test, without thread, run and tool call). */
    public FlowExecution record(String flowId, Integer version, String threadId, String runId, String toolCallId, FlowRun run) {
        FlowExecution execution = new FlowExecution(Ids.newId("fexec_"), flowId, version, threadId, runId, toolCallId, run.status(),
                run.startedAt(), run.durationMs(), run.result(), run.error(), run.steps());
        executions.save(execution);
        return execution;
    }

    public List<FlowExecution> executions(String flowId, boolean onlyErrors, int limit) {
        get(flowId);
        return executions.list(flowId, onlyErrors, limit);
    }

    public FlowExecution execution(String flowId, String executionId) {
        get(flowId);
        return executions.find(flowId, executionId)
                .orElseThrow(() -> new NotFoundException("No execution found with id '" + executionId + "' in flow '" + flowId + "'."));
    }

    /**
     * 409 when another flow, published or not, has this tool name: in its draft, in its published version or in the
     * name assistants declare it by. Assistants find a flow by its name, so two flows with one name would be mixed up.
     */
    private void refuseNameOfAnotherFlow(FlowGraph draft, String flowId) {
        String name = draft.trigger() == null ? null : draft.trigger().name();
        if (name == null || name.isBlank()) {
            return;
        }
        store.list().stream()
                .filter(f -> !f.id().equals(flowId))
                .filter(f -> name.equals(f.draft().trigger() == null ? null : f.draft().trigger().name())
                        || name.equals(f.publishedToolName()) || name.equals(f.toolName()))
                .findFirst()
                .ifPresent(f -> {
                    throw new ConflictException("The flow '" + (f.name() == null ? f.id() : f.name()) + "' (" + f.id()
                            + ") already uses the tool name '" + name + "'; choose another name.");
                });
    }

    /** 409 when a dynamic, system or internal tool, or another published flow, already has this name. */
    public void refuseTakenName(String name, String flowId) {
        if (systemTools.isSystem(name)) {
            throw new ConflictException("'" + name + "' is the name of a system tool; rename the trigger.");
        }
        if (internalTools.isReserved(name)) {
            throw new ConflictException("'" + name + "' is the name of an internal tool; rename the trigger.");
        }
        if (tools.find(name).isPresent()) {
            throw new ConflictException("A tool named '" + name + "' already exists in the catalog; rename the trigger.");
        }
        published(name).filter(f -> !f.id().equals(flowId)).ifPresent(f -> {
            throw new ConflictException("The flow '" + f.name() + "' (" + f.id() + ") already publishes the tool '" + name + "'; rename the trigger.");
        });
    }

    private FlowGraph draft(FlowViews.Request request) {
        if (request == null) {
            throw new ValidationException("The body is required: name, trigger, nodes and edges.");
        }
        FlowGraph graph = request.graph();
        validator.validate(graph);
        return graph;
    }

    private static String name(FlowViews.Request request, FlowGraph draft) {
        String name = request.name() == null || request.name().isBlank() ? draft.trigger().name() : request.name().strip();
        if (name.length() > 100) {
            throw new ValidationException("name can have up to 100 characters.");
        }
        return name;
    }

    private void record(String type, String flowId, Map<String, Object> detail) {
        Map<String, Object> d = new java.util.LinkedHashMap<>(detail);
        d.put("flow_id", flowId);
        audit.record(AuditEvent.of(type).withDetail(d));
    }
}
