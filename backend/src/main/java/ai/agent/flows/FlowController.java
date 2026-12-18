package ai.agent.flows;

import ai.agent.api.v1.dto.DeletedResponse;
import ai.agent.api.v1.dto.ListResponse;
import ai.agent.common.Page;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Tool flows: the draft, its tests, the published versions and the executions. Off (404) with AGENT_FLOWS_ENABLED=false. */
@RestController
@RequestMapping("/flows")
@ConditionalOnProperty(name = "agent.flows.enabled", havingValue = "true", matchIfMissing = true)
public class FlowController {

    static final int DEFAULT_EXECUTIONS = 50;
    static final int MAX_EXECUTIONS = 200;

    private final FlowService flows;

    public FlowController(FlowService flows) {
        this.flows = flows;
    }

    @GetMapping
    public ListResponse<FlowViews.View> list() {
        return list(flows.list().stream().map(FlowViews.View::of).toList());
    }

    @PostMapping
    public FlowViews.View create(@RequestBody(required = false) FlowViews.Request body) {
        return FlowViews.View.of(flows.create(body));
    }

    @GetMapping("/{id}")
    public FlowViews.View get(@PathVariable String id) {
        return FlowViews.View.of(flows.get(id));
    }

    @PutMapping("/{id}")
    public FlowViews.View update(@PathVariable String id, @RequestBody(required = false) FlowViews.Request body) {
        return FlowViews.View.of(flows.update(id, body));
    }

    @DeleteMapping("/{id}")
    public DeletedResponse delete(@PathVariable String id) {
        flows.delete(id);
        return new DeletedResponse(id, "flow", true);
    }

    @PostMapping("/{id}/publish")
    public FlowViews.View publish(@PathVariable String id) {
        return FlowViews.View.of(flows.publish(id));
    }

    @PostMapping("/{id}/unpublish")
    public FlowViews.View unpublish(@PathVariable String id) {
        return FlowViews.View.of(flows.unpublish(id));
    }

    @PostMapping("/{id}/test")
    public FlowViews.ExecutionView test(@PathVariable String id, @RequestBody(required = false) FlowViews.TestRequest body) {
        return FlowViews.ExecutionView.of(flows.test(id, body == null ? null : body.arguments()), true);
    }

    /** The latest first; {@code status=error} keeps only errors and limits. */
    @GetMapping("/{id}/executions")
    public ListResponse<FlowViews.ExecutionView> executions(@PathVariable String id, @RequestParam(required = false) String status,
                                                            @RequestParam(required = false) Integer limit) {
        int n = limit == null ? DEFAULT_EXECUTIONS : Math.max(1, Math.min(limit, MAX_EXECUTIONS));
        return list(flows.executions(id, "error".equals(status), n).stream().map(e -> FlowViews.ExecutionView.of(e, false)).toList());
    }

    @GetMapping("/{id}/executions/{executionId}")
    public FlowViews.ExecutionView execution(@PathVariable String id, @PathVariable String executionId) {
        return FlowViews.ExecutionView.of(flows.execution(id, executionId), true);
    }

    static <T> ListResponse<T> list(List<T> data) {
        return ListResponse.of(new Page<>(data, null, null, false));
    }
}
