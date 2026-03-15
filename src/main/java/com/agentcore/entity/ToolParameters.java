package com.agentcore.entity;

import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class ToolParameters {

    private String type;

    private Map<String, ToolProperty> properties;

    private List<String> required;
}
