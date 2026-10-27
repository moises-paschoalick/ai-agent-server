package com.agentcore.controller;

import com.agentcore.dto.ChatReply;
import com.agentcore.dto.ToolResultRequest;
import com.agentcore.errors.ValidationException;
import com.agentcore.services.ChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ToolResultController {

    private final ChatService chatService;

    @PostMapping("/tools/result")
    public ChatReply toolResult(@RequestBody ToolResultRequest request) {
        if (request.conversationId() == null) {
            throw new ValidationException("conversation_id is required");
        }
        return chatService.toolResult(request);
    }
}
