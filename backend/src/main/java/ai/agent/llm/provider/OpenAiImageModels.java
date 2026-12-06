package ai.agent.llm.provider;

import dev.langchain4j.model.image.ImageModel;
import dev.langchain4j.model.openai.OpenAiImageModel;

import java.time.Duration;

/** OpenAI image models (Images API), kept here so vendor classes stay in this package. */
public final class OpenAiImageModels {

    private OpenAiImageModels() {
    }

    /** One client per size (the size is fixed per client); no retries, since every call costs money. */
    public static ImageModel create(String apiKey, String baseUrl, String modelName, String size, Duration timeout) {
        return OpenAiImageModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .modelName(modelName)
                .size(size)
                .timeout(timeout)
                .maxRetries(0)
                .build();
    }
}
