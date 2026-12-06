package ai.agent.llm.provider;

import ai.agent.llm.ProviderSettings;
import dev.langchain4j.data.audio.Audio;
import dev.langchain4j.model.openai.OpenAiAudioTranscriptionModel;
import dev.langchain4j.model.openai.OpenAiTextToSpeechModel;

/** OpenAI audio models (Audio API), kept here so vendor classes stay in this package. */
public final class OpenAiAudioModels {

    private OpenAiAudioModels() {
    }

    public static String transcribe(ProviderSettings settings, String modelName, byte[] audio, String mimeType) {
        return OpenAiAudioTranscriptionModel.builder()
                .apiKey(settings.apiKey())
                .baseUrl(settings.baseUrl())
                .modelName(modelName)
                .timeout(settings.timeout())
                .maxRetries(settings.maxRetries())
                .build()
                .transcribeToText(Audio.builder().binaryData(audio).mimeType(mimeType).build());
    }

    /** MP3, the default format of the API. */
    public static byte[] speak(ProviderSettings settings, String modelName, String voice, String text) {
        return OpenAiTextToSpeechModel.builder()
                .apiKey(settings.apiKey())
                .baseUrl(settings.baseUrl())
                .modelName(modelName)
                .voice(voice)
                .timeout(settings.timeout())
                .maxRetries(settings.maxRetries())
                .build()
                .synthesize(text).audio().binaryData();
    }
}
