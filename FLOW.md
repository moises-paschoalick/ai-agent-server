````
CLIENT
|
| POST /chat
| {
|   conversationId
|   prompt
| }
v

ChatController
|
| receive ChatRequestDTO
v

ChatService.processPrompt()
|
| get conversation history
v

MemoryService
|
| load messages
v

ChatService
|
| build prompt
v

LangChain4j Model
(OpenAiChatModel)

|
| generate response
v

ChatService
|
| save response to memory
v

MemoryService

|
v

ChatController
|
| return ChatResponseDTO
v

CLIENT

```

More tecnical:

```
HTTP REQUEST
   |
   v
ChatController
   |
   | map JSON -> ChatRequestDTO
   v
ChatService.processPrompt(conversationId, prompt)
   |
   |----> MemoryService.getHistory()
   |         |
   |         v
   |     ConversationMemoryStore
   |
   |
   |----> PromptBuilder
   |
   v
LangChain4j
   |
   | OpenAiChatModel.generate()
   v
LLM (OpenAI)
   |
   v
LangChain4j Response
   |
   v
ChatService
   |
   | MemoryService.addMessage()
   v
ConversationMemoryStore
   |
   v
ChatResponseDTO
   |
   v
ChatController
   |
   v
HTTP RESPONSE
```
