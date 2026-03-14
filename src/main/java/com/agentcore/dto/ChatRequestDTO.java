package com.agentcore.dto;

import lombok.Data;

@Data
public class ChatRequestDTO {

    private String conversationId;
    private String prompt;

}
