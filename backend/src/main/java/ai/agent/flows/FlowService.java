package ai.agent.flows;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.common.Ids;
import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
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

    public FlowService(FlowStore store, FlowExecutionStore executions, FlowGraphValidator validator, FlowExecutor executor,
                       ToolRepository tools, SystemToolExecutor systemTools, InternalToolExecutor internalTools, AuditLog audit,
                       Clock clock) {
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

    public List<Flow> published() {
        return store.list().stream().filter(f -> f.publishedToolName() != null).toList();
    }

    public synchronized Flow create(FlowViews.Request request) {
        FlowGraph draft = draft(request);
        long now = clock.instant().getEpochSecond();
        Flow flow = new Flow(Ids.newId("flow_"), name(request, draft), draft, List.of(), null, null, now, now);
        store.save(flow);
        record("flow_created", flow.id(), Map.of());
        return flow;
    }

    public synchronized Flow update(String id, FlowViews.Request request) {
        Flow current = get(id);
        FlowGraph draft = draft(request);
        Flow flow = new Flow(id, name(request, draft), draft, current.versions(), current.publishedVersion(), current.lastTestArguments(),
                current.createdAt(), clock.instant().getEpochSecond());
        store.save(flow);
        record("flow_updated", id, Map.of());
        return flow;
    }

    public synchronized void delete(String id) {
        get(id);
        executions.deleteFlow(id);
        store.delete(id);
        record("flow_deleted", id, Map.of());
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
