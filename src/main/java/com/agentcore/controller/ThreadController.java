package com.agentcore.controller;


import com.agentcore.entity.Message;
import com.agentcore.services.MemoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/threads")
@RequiredArgsConstructor
public class ThreadController {

    private final MemoryService memorySerice;

    @PostMapping
    public Map<String, String> createThread() {
        String conversationId = memorySerice.createThread();
        return Map.of("conversation_id", conversationId);

    }

    @GetMapping
    public List<String> listTreads() {
        return memorySerice.listThreads();
    }

    @GetMapping("/{conversationId}/history")
    public List<Message> history(@PathVariable String conversationId) {
        return memorySerice.getHistory(conversationId);
    }

    @DeleteMapping("/{conversationID}")
    public Map<String, String> delete(@PathVariable String conversationId) {

        boolean success = memorySerice.deleteThread(conversationId);
        if(!success) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Thread not found");
        }

        return Map.of("message", "Thread deleted");

    }


}
