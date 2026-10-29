package com.agentcore.runs;

import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.InMemoryConversationStore;

class InMemoryRunStoreTest extends RunStoreContract {

    private final ConversationStore conversations = new InMemoryConversationStore();

    @Override
    protected RunStore fresh() {
        return new InMemoryRunStore();
    }

    @Override
    protected RunStore reopen() {
        return store;
    }

    @Override
    protected ConversationStore conversations() {
        return conversations;
    }
}
