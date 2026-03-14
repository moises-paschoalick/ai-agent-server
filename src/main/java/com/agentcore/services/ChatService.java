package com.agentcore.services;

import com.agentcore.dto.ChatResponseDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ChatService {

    private final MemoryService memoryService;

    public ChatResponseDTO processPrompt(String conversationId, String prompt) {

        var history = memoryService.getHistory(conversationId);

        // aqui vamos integrar com LangChain4j depois
        // futuramente chamar LLM
        String response = "processing: " + prompt;

        // salvar na memória
        memoryService.addMessage(conversationId, prompt, response);
        return new ChatResponseDTO(response);
    }


}
