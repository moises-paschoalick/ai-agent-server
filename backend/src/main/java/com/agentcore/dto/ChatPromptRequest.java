package com.agentcore.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Body of POST /chat. */
public record ChatPromptRequest(@JsonProperty("conversation_id") String conversationId, String prompt) {}
