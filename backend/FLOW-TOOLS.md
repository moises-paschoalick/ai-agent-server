## Tools

```
Client
  │
  ▼
ChatController
  │
  ▼
ChatService
  │
  ├── MemoryService
  │
  ├── ToolRegistry
  │
  ▼
LLM (LangChain4j ChatModel)
  │
  ├── normal response
  │
  └── ToolCall request
          │
          ▼
      ToolExecutor
          │
          ▼
      ToolResult
          │
          ▼
      ChatService
          │
          ▼
      LLM (second call)
          │
          ▼
      Final response
```
ToolRegistry


tools.json
   │
   ▼
ToolRepository
   │
   ▼
ToolConverter
   │
   ▼
ToolRegistry
   │
   ▼
List<ToolSpecification>