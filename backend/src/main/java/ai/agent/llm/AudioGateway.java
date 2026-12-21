package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.llm.keys.LlmSettings;
import org.springframework.beans.factory.annotation.Autowired;
import ai.agent.errors.ValidationException;
import ai.agent.llm.provider.OpenAiAudioModels;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Supplier;

/** Speech to text and text to speech with a "provider:model" of the {@value #PROVIDER} provider, the only one with audio for now. */
@Component
public class AudioGateway {

    /** Longest text of one {@link #speak} call. */
    public static final int MAX_SPEECH_TEXT = 4096;

    private static final String PROVIDER = "openai";
    /** Names that providers and clients use for formats the API only recognizes by another name. */
    private static final Map<String, String> MIME_TYPES = Map.of("audio/opus", "audio/ogg", "application/ogg", "audio/ogg",
            "audio/mp3", "audio/mpeg", "audio/x-m4a", "audio/m4a", "audio/x-flac", "audio/flac");

    private final Supplier<AgentLlmProperties> settings;

    public AudioGateway(AgentLlmProperties properties) {
        this.settings = () -> properties;
    }

    /** Follows the keys saved in the playground. */
    @Autowired
    public AudioGateway(LlmSettings llm) {
        this.settings = llm::current;
    }

    /** 400 naming {@code param} when the model cannot be used for audio. */
    public void check(String model, String param) {
        modelName(model, param);
    }

    public String transcribe(String model, byte[] audio, String mimeType) {
        return OpenAiAudioModels.transcribe(settings(), modelName(model, null), audio, typeOf(audio, mimeType));
    }

    /**
     * The format by the first bytes: the API goes by the file name, made from the type, and the declared type may be
     * wrong (Telegram delivers M4A files as audio/mpeg). Unknown content keeps the declared one.
     */
    private static String typeOf(byte[] audio, String declared) {
        String detected = detect(audio);
        if (detected != null) {
            return detected;
        }
        String type = declared.split(";")[0].strip().toLowerCase();
        return MIME_TYPES.getOrDefault(type, type);
    }

    /** The type of an audio by its first bytes, or null when it is none of the formats the API accepts. */
    public static String detect(byte[] audio) {
        String start = new String(audio, 0, Math.min(audio.length, 12), StandardCharsets.ISO_8859_1);
        if (start.startsWith("ftyp", 4)) {
            return "audio/m4a";
        }
        if (start.startsWith("OggS")) {
            return "audio/ogg";
        }
        if (start.startsWith("ID3")) {
            return "audio/mpeg";
        }
        if (start.startsWith("fLaC")) {
            return "audio/flac";
        }
        if (start.startsWith("RIFF") && start.startsWith("WAVE", 8)) {
            return "audio/wav";
        }
        if (start.startsWith("\u001A\u0045\u00DF\u00A3")) {
            return "audio/webm";
        }
        // An MP3 without tags starts with a frame: 11 bits on, and a layer (AAC has none)
        boolean frame = audio.length > 1 && (audio[0] & 0xFF) == 0xFF && (audio[1] & 0xE0) == 0xE0 && (audio[1] & 0x06) != 0;
        return frame ? "audio/mpeg" : null;
    }

    /** The text as MP3. */
    public byte[] speak(String model, String voice, String text) {
        return OpenAiAudioModels.speak(settings(), modelName(model, null), voice, text);
    }

    private String modelName(String model, String param) {
        String prefix = PROVIDER + ":";
        String field = param == null ? "" : param + ": ";
        if (!model.startsWith(prefix) || model.length() == prefix.length()) {
            throw new ValidationException(field + "audio needs a model of the '" + PROVIDER + "' provider, as " + prefix + "model, got '"
                    + model + "'", param);
        }
        AgentLlmProperties.Provider provider = settings.get().providers().get(PROVIDER);
        if (provider == null || !provider.active()) {
            throw new ValidationException(field + "provider '" + PROVIDER + "' is not configured.", param);
        }
        return model.substring(prefix.length());
    }

    private ProviderSettings settings() {
        AgentLlmProperties properties = settings.get();
        AgentLlmProperties.Provider provider = properties.providers().get(PROVIDER);
        return new ProviderSettings(provider.apiKey(), provider.baseUrl(),
                provider.timeout() != null ? provider.timeout() : properties.timeout(),
                provider.maxRetries() != null ? provider.maxRetries() : properties.maxRetries(), null);
    }
}
