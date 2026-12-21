package ai.agent.controller;

import ai.agent.errors.NotFoundException;
import ai.agent.security.ApiKeys;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * The playground key, for the playground's settings: copied from there, it calls the API from curl, scripts and the
 * API docs. Answers only a request that carries that same key, which is what the front's proxy adds; a request with
 * a key of AGENT_API_KEYS gets 404. Whoever can open the playground can already use the API through it.
 */
@RestController
public class PlaygroundKeyController {

    private static final String BEARER = "Bearer ";

    private final ApiKeys keys;

    public PlaygroundKeyController(ApiKeys keys) {
        this.keys = keys;
    }

    @GetMapping("/playground/api-key")
    public ResponseEntity<Map<String, String>> apiKey(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String key = authorization.startsWith(BEARER) ? authorization.substring(BEARER.length()).strip() : "";
        if (!keys.isPlayground(key)) {
            throw new NotFoundException("Only the playground reads its key.");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("key", key));
    }
}
