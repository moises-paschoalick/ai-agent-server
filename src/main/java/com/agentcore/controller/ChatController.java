package com.agentcore.controller;

import com.agentcore.dto.ChatRequestDTO;
import com.agentcore.dto.ChatResponseDTO;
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
    public ChatResponseDTO chat(@RequestBody ChatRequestDTO request) {

        if (request.getConversationId() == null || request.getPrompt() == null) {
            throw new ValidationException("conversationId and prompt are required");
        }

        return chatService.processPrompt(
                request.getConversationId(),
                request.getPrompt()
        );
    }

}
