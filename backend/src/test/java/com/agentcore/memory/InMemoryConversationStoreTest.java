package com.agentcore.memory;

class InMemoryConversationStoreTest extends ConversationStoreContract {

    @Override
    protected ConversationStore fresh() {
        return new InMemoryConversationStore();
    }

    @Override
    protected ConversationStore reopen() {
        return store;
    }
}
