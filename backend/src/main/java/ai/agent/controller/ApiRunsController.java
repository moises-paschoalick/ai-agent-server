package ai.agent.controller;

import ai.agent.api.v1.dto.ListResponse;
import ai.agent.runs.Run;
import ai.agent.security.ApiKeys;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * The runs that came from programs, through POST /chat with a client's key or through /v1 with any key, newest first,
 * for the API item of the Channels screen. Each one says its entry and the hash of the key that created it.
 */
@RestController
public class ApiRunsController {

    private final RunItems items;
    private final ApiKeys keys;

    public ApiRunsController(RunItems items, ApiKeys keys) {
        this.items = items;
        this.keys = keys;
    }

    /** A playground item plus where the run came in and which key sent it. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Item(@JsonUnwrapped RunItems.Item run, String entry, String caller, boolean playgroundKey) {}

    @GetMapping("/api-runs")
    public ListResponse<Item> runs(@RequestParam(name = "assistant_id", required = false) String assistantId,
                                   @RequestParam(required = false) String caller,
                                   @RequestParam(required = false) Integer limit,
                                   @RequestParam(required = false) String before) {
        return items.page(Run.ORIGIN_API, assistantId, caller, limit, before,
                (run, item) -> new Item(item, run.entry(), run.caller(), keys.isPlaygroundCaller(run.caller())));
    }
}
