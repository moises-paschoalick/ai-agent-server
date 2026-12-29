package ai.agent.llm.provider;

import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.HttpClientBuilderFactory;
import dev.langchain4j.http.client.jdk.JdkHttpClientBuilderFactory;

/**
 * Keeps the JDK client for every model. Without it, the Apache client, which is here only for the MCP servers, would be
 * found on the classpath and take its place. Registered in META-INF/services.
 */
public class ModelHttpClientFactory implements HttpClientBuilderFactory {

    @Override
    public HttpClientBuilder create() {
        return new JdkHttpClientBuilderFactory().create();
    }

    @Override
    public int priority() {
        return DEFAULT_PRIORITY + 1;
    }
}
