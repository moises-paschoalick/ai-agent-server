package com.agentcore.controller;


import com.agentcore.entity.ToolDefinition;
import com.agentcore.services.ToolRegistryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/tools")
@RequiredArgsConstructor
public class ToolController {

    private final ToolRegistryService toolService;

    @GetMapping
    public List<ToolDefinition> listTools() {
        return toolService.getAllTools();
    }

}
