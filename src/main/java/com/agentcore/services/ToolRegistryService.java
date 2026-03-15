package com.agentcore.services;


import com.agentcore.entity.ToolDefinition;
import com.agentcore.repository.ToolRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ToolRegistryService {

    private final ToolRepository repository;

    public List<ToolDefinition> getAllTools() {
        return repository.loadTools();
    }

}
