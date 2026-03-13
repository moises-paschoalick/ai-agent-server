# ai-java-spring-langchain4j

A simple Spring Boot application demonstrating the integration of LangChain4j with OpenAI's GPT model. It exposes a REST endpoint that receives a JSON payload and uses a prompt template to dynamically generate jokes based on the provided adjective and content parameters.

---

## 🚀 Tech Stack

- **Java 21**
- **Spring Boot 3.x**
- **LangChain4j 0.36.2**
- **OpenAI GPT-3.5 Turbo**

---

## 📋 Prerequisites

- Java 21+
- Maven 3.8+
- OpenAI API Key

---

## ⚙️ Configuration

### 1. Set the environment variable

**Linux/Mac**
```bash
export OPENAI_API_KEY=sk-...
```

**Windows**
```cmd
set OPENAI_API_KEY=sk-...
```

**IntelliJ IDEA** → Edit Configurations → Environment Variables → `OPENAI_API_KEY=sk-...`

### 2. application.properties

```properties
openai.api.key=${OPENAI_API_KEY}
```

---

## 📦 Dependencies

### Maven
```xml
<!-- LangChain4j Core -->
<dependency>
    <groupId>dev.langchain4j</groupId>
    <artifactId>langchain4j</artifactId>
    <version>0.36.2</version>
</dependency>

<!-- LangChain4j OpenAI Integration -->
<dependency>
    <groupId>dev.langchain4j</groupId>
    <artifactId>langchain4j-open-ai</artifactId>
    <version>0.36.2</version>
</dependency>
```

### Gradle
```groovy
implementation 'dev.langchain4j:langchain4j:0.23.0'
implementation 'dev.langchain4j:langchain4j-open-ai:0.36.2'
```

---

## 📁 Project Structure

```
src/
└── main/
    └── java/
        └── com/example/langchain/
            ├── LangchainApplication.java
            ├── controller/
            │   └── PromptController.java
            └── dto/
                └── JokeRequest.java
```

---

## 🔌 API Endpoint

### Generate a Joke

**POST** `/ai/joke`

#### Request Body
```json
{
  "adjective": "funny",
  "content": "computers"
}
```

#### Response
```
Why don't computers ever get hungry? Because they already have plenty of bytes!
```

---

## ▶️ Running the Application

```bash
mvn spring-boot:run
```

---

## 🧪 Testing with cURL

```bash
curl -X POST http://localhost:8080/ai/joke \
  -H "Content-Type: application/json" \
  -d '{"adjective": "funny", "content": "computers"}'
```

---

## 📚 References

- [LangChain4j Basics - Baeldung](https://www.baeldung.com/java-langchain-basics)
- [LangChain4j Official Docs](https://docs.langchain4j.dev)
- [OpenAI API Reference](https://platform.openai.com/docs/api-reference)

---

## 📄 License

This project is intended for study and demonstration purposes.