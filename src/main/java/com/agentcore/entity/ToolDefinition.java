package com.agentcore.entity;

import lombok.Data;

@Data
public class ToolDefinition {

    private String name;
    private String description;
    private ToolParameters parameters;
    private boolean strict;

}
