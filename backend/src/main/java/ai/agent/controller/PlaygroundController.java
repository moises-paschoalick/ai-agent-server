package ai.agent.controller;

import ai.agent.api.v1.dto.ListResponse;
import ai.agent.runs.Run;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * What was sent from the playground: one item per run of POST /chat made with the playground key, newest first, for the
 * Channels screen; also the /chat runs stored before the origin existed.
 */
@RestController
@RequestMapping("/playground")
public class PlaygroundController {

    private final RunItems items;

    public PlaygroundController(RunItems items) {
        this.items = items;
    }

    @GetMapping("/messages")
    public ListResponse<RunItems.Item> messages(@RequestParam(name = "assistant_id", required = false) String assistantId,
                                                @RequestParam(required = false) Integer limit,
                                                @RequestParam(required = false) String before) {
        return items.page(Run.ORIGIN_PLAYGROUND, assistantId, null, limit, before, (run, item) -> item);
    }
}
