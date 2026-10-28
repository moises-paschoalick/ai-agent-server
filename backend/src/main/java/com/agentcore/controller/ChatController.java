package com.agentcore.controller;

import com.agentcore.dto.ChatPromptRequest;
import com.agentcore.dto.ChatReply;
import com.agentcore.errors.ValidationException;
import com.agentcore.services.ChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @PostMapping
    public ChatReply chat(@RequestBody ChatPromptRequest request) {

        if (request.conversationId() == null || request.prompt() == null) {
            throw new ValidationException("conversation_id and prompt are required");
        }

        return chatService.chat(request.conversationId(), request.prompt(), request.assistantId());
    }

}
