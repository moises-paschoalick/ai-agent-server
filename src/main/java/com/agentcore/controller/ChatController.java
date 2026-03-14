package com.agentcore.controller;

import com.agentcore.dto.ChatRequestDTO;
import com.agentcore.dto.ChatResponseDTO;
import com.agentcore.services.ChatService;
import dev.langchain4j.model.chat.response.ChatResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @PostMapping
    public ChatResponseDTO chat(@RequestBody ChatRequestDTO request) {

        if (request.getConversationId() == null || request.getPrompt() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "conversationId and prompt are required");
        }

        return chatService.processPrompt(
                request.getConversationId(),
                request.getPrompt()
        );
    }

}
