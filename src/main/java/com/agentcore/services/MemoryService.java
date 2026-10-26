package com.agentcore.services;

import com.agentcore.common.Ids;
import com.agentcore.entity.Message;
import com.agentcore.errors.NotFoundException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
        String conversationId = Ids.newId("thread_");
        conversations.put(conversationId, new ArrayList<>());
        return conversationId;
    }

    public List<String> listThreads() {
        return new ArrayList<>(conversations.keySet());
    }

    public List<Message> getHistory(String conversationId) {
        return requireConversation(conversationId);
    }

    public void deleteThread(String conversationId) {
        if (conversations.remove(conversationId) == null) {
            throw notFound(conversationId);
        }
    }

    public void addMessage(String conversationId, String userPrompt, String response) {

        List<Message> history = requireConversation(conversationId);

        history.add(new Message("user", userPrompt));
        history.add(new Message("assistant", response));

    }

    private List<Message> requireConversation(String conversationId) {
        List<Message> history = conversations.get(conversationId);
        if (history == null) {
            throw notFound(conversationId);
        }
        return history;
    }

    private static NotFoundException notFound(String conversationId) {
        return new NotFoundException("No thread found with id '" + conversationId + "'.");
    }

}
