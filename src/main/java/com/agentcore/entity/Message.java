package com.agentcore.entity;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class Message {

    private String role; // "user" or "assistant"
    private String content;

}
