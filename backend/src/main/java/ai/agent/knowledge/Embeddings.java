package ai.agent.knowledge;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.costs.CallCost;
import ai.agent.engine.LlmFailures;
import ai.agent.errors.ValidationException;
import ai.agent.llm.EmbeddingModels;
import ai.agent.llm.ProviderRegistry;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.exception.AuthenticationException;
import dev.langchain4j.exception.InvalidRequestException;
import dev.langchain4j.exception.ModelNotFoundException;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.request.EmbeddingInputType;
import dev.langchain4j.model.embedding.request.EmbeddingRequest;
import dev.langchain4j.model.embedding.response.EmbeddingResponse;
import dev.langchain4j.model.output.TokenUsage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Texts to vectors with a "provider:model". Each call leaves an embedding_call in the audit with its tokens and cost,
 * never the text.
 */
@Component
public class Embeddings {

    /** Gemini takes up to 100 texts per call; OpenAI, 300,000 tokens: 64 of the largest chunk (4,096) fit. */
    static final int BATCH = 64;

    public enum Operation { INDEX, SEARCH, CHECK }

    /** What the audit links the call to; all null outside a conversation. */
    public record Scope(String threadId, String runId, String assistantId) {

        public static final Scope NONE = new Scope(null, null, null);
    }

    private final ProviderRegistry providers;
    private final EmbeddingModels models;
    private final AuditLog audit;
    private final String configured;

    public Embeddings(ProviderRegistry providers, EmbeddingModels models, AuditLog audit,
                      @Value("${agent.embedding.model:}") String configured) {
        this.providers = providers;
        this.models = models;
        this.audit = audit;
        this.configured = configured.strip();
    }

    /** AGENT_EMBEDDING_MODEL, else the recommended model of the first provider with a key; null when there is none. */
    public String defaultModel() {
        return configured.isEmpty() ? models.recommended(providers) : configured;
    }

    public List<EmbeddingModels.EmbeddingModelInfo> suggested() {
        return models.available(providers);
    }

    /** The model to use for a new base; 400 when none was given and there is no default. */
    public String modelOrDefault(String model) {
        String chosen = model == null || model.isBlank() ? defaultModel() : model.strip();
        if (chosen == null) {
            throw new ValidationException("No embedding model: add an OpenAI or Gemini key, or set AGENT_EMBEDDING_MODEL "
                    + "(provider:model).", "embedding_model");
        }
        return chosen;
    }

    /** Embeds a short text, so a wrong model or key fails now: the number of dimensions, or 400 naming embedding_model. */
    public int check(String model) {
        client(model);
        try {
            return embed(model, List.of("test"), Operation.CHECK, Scope.NONE).getFirst().length;
        } catch (EmbeddingException e) {
            throw new ValidationException(e.getMessage(), "embedding_model");
        }
    }

    /** One vector per text, in order. */
    public List<float[]> embed(String model, List<String> texts, Operation operation, Scope scope) {
        EmbeddingModel client;
        try {
            client = client(model);
        } catch (ValidationException e) {
            // The base was created with a provider that has no key anymore
            throw new EmbeddingException(LlmFailures.SERVER_ERROR, e.getMessage());
        }
        List<float[]> vectors = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += BATCH) {
            vectors.addAll(call(client, model, texts.subList(i, Math.min(i + BATCH, texts.size())), operation, scope));
        }
        return vectors;
    }

    private List<float[]> call(EmbeddingModel client, String model, List<String> texts, Operation operation, Scope scope) {
        EmbeddingRequest.Builder request = EmbeddingRequest.builder().inputs(texts.toArray(String[]::new));
        if (client.supportedParameters().stream().anyMatch(p -> p.type() == EmbeddingInputType.class)) {
            request.inputType(operation == Operation.SEARCH ? EmbeddingInputType.QUERY : EmbeddingInputType.DOCUMENT);
        }
        long start = System.nanoTime();
        try {
            EmbeddingResponse response = client.embed(request.build());
            List<float[]> vectors = response.embeddings().stream().map(Embedding::vector).toList();
            if (vectors.size() != texts.size() || vectors.stream().anyMatch(v -> v.length == 0)) {
                throw new IllegalStateException("Got " + vectors.size() + " vectors for " + texts.size() + " texts");
            }
            record(model, start, response.tokenUsage(), operation, scope, "success", null);
            return vectors;
        } catch (RuntimeException e) {
            var failure = LlmFailures.classify(e, null, model);
            record(model, start, null, operation, scope, "error", failure.code());
            throw new EmbeddingException(failure.code(), describe(model, e, failure.code()));
        }
    }

    private void record(String model, long start, TokenUsage usage, Operation operation, Scope scope, String outcome, String error) {
        Integer tokens = usage == null ? null : usage.inputTokenCount();
        CallCost cost = CallCost.of(models.pricing(model), tokens, 0);
        audit.record(AuditEvent.of(AuditEvent.EMBEDDING_CALL).withScope(scope.threadId(), scope.runId(), scope.assistantId())
                .withCall(model, (System.nanoTime() - start) / 1_000_000, tokens, tokens == null ? null : 0, tokens)
                .withOutcome(outcome, error)
                .withCost(cost == null ? null : cost.total(), cost == null ? null : cost.input(), cost == null ? null : cost.output())
                .withDetail(Map.of("operation", operation.name().toLowerCase())));
    }

    /** Fixed messages: the provider's own may carry part of the key. */
    private static String describe(String model, RuntimeException e, String code) {
        return switch (e) {
            case ModelNotFoundException ignored -> "The provider does not have the model " + model + ".";
            case AuthenticationException ignored -> "The provider refused the API key of " + model + ".";
            case InvalidRequestException ignored -> "The provider refused the request to " + model
                    + ": check that it is an embedding model.";
            default -> switch (code) {
                case LlmFailures.RATE_LIMIT -> "The rate limit of " + model + " was exceeded. Try again later.";
                case LlmFailures.TIMEOUT -> model + " took too long to answer.";
                default -> "The call to " + model + " failed.";
            };
        };
    }

    private EmbeddingModel client(String model) {
        ProviderRegistry.ModelRef ref = providers.split(model);
        if (ref == null) {
            throw new ValidationException("embedding_model must be provider:model, with a known provider, got '" + model + "'",
                    "embedding_model");
        }
        if (!providers.isActive(ref.providerId())) {
            throw new ValidationException("Provider '" + ref.providerId() + "' is not configured.", "embedding_model");
        }
        EmbeddingModel client = providers.provider(ref.providerId()).embeddingModel(ref.modelName());
        if (client == null) {
            throw new ValidationException("Provider '" + ref.providerId() + "' has no embeddings: use a model of OpenAI, Gemini "
                    + "or another provider that has them.", "embedding_model");
        }
        return client;
    }
}
