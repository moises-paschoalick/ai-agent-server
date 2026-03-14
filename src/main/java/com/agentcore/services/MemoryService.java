package com.agentcore.services;

import com.agentcore.entity.Message;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class MemoryService {

    // The first version, the simplest approach is an in-memory storre
    // usign HashMap. Later this ca be replaced with
    // - Redis
    // - ChatMemory Langchain4j

    // conversationId -> list of messages
    private final Map<String, List<Message>> conversations = new ConcurrentHashMap<>();

    public String createThread() {
        String conversationId = UUID.randomUUID().toString();
        conversations.put(conversationId, new ArrayList<>());
        return conversationId;
    }

    public List<String> listThreads() {
        return new ArrayList<>(conversations.keySet());
    }

    public List<Message> getHistory(String conversationId) {
        return conversations.getOrDefault(conversationId, new ArrayList<>());
    }

    public boolean deleteThread(String conversationId) {
        return conversations.remove(conversationId) != null;
    }

    public void addMessage(String conversationId, String userPrompt, String response) {

        List<Message> history = conversations.computeIfAbsent(
                conversationId,
                id -> new ArrayList<>()
        );

        history.add(new Message("user", userPrompt));
        history.add(new Message("assistant", response));

    }


}
