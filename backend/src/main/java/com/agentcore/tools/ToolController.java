package com.agentcore.tools;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/tools")
public class ToolController {

    private final ToolService service;

    public ToolController(ToolService service) {
        this.service = service;
    }

    @GetMapping
    public List<ToolView> list() {
        return service.list();
    }

    @GetMapping("/{name}")
    public ToolView get(@PathVariable String name) {
        return service.get(name);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ToolView create(@RequestBody ToolDefinition.Request request) {
        return service.create(request);
    }

    @PutMapping("/{name}")
    public ToolView update(@PathVariable String name, @RequestBody ToolDefinition.Request request) {
        return service.update(name, request);
    }

    @DeleteMapping("/{name}")
    public Map<String, String> delete(@PathVariable String name) {
        service.delete(name);
        return Map.of("message", "Tool deleted");
    }
}
