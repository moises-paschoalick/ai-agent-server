package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.errors.ValidationException;
import ai.agent.support.FakeOpenAiAudio;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AudioGatewayTest {

    private final FakeOpenAiAudio api = new FakeOpenAiAudio();

    private AudioGateway gateway(String key) {
        return new AudioGateway(new AgentLlmProperties("openai:x", 0.3, Duration.ofSeconds(5), 0, 4096, Map.of("openai",
                new AgentLlmProperties.Provider("openai-compatible", key, api.url(), null, null, null, null, null)), null, null));
    }

    @AfterEach
    void close() {
        api.close();
    }

    @Test
    void transcribesWithTheModelAndAFileNameTheApiRecognizes() {
        assertThat(gateway(FakeOpenAiAudio.KEY).transcribe("openai:whisper-1", "som".getBytes(), "audio/ogg; codecs=opus")).isEqualTo("que horas fecha?");
        FakeOpenAiAudio.Call call = api.calls.getFirst();
        assertThat(call.route()).isEqualTo("transcriptions");
        assertThat(call.authorization()).isEqualTo("Bearer " + FakeOpenAiAudio.KEY);
        assertThat(call.body()).contains("whisper-1").contains("som").contains(".ogg\"");

        gateway(FakeOpenAiAudio.KEY).transcribe("openai:whisper-1", "som".getBytes(), "audio/x-m4a");
        assertThat(api.calls.getLast().body()).contains(".m4a\"");
    }

    @Test
    void theContentSaysTheFormatWhenTheDeclaredTypeIsWrong() {
        Map<String, String> files = Map.of("\0\0\0 ftypM4A ", ".m4a", "OggS....", ".ogg", "ID3....", ".mp3", "fLaC", ".flac", "RIFF....WAVE", ".wav");
        byte[] webm = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 1};
        gateway(FakeOpenAiAudio.KEY).transcribe("openai:whisper-1", webm, "audio/mpeg");
        assertThat(api.calls.getLast().body()).contains(".webm\"");
        assertThat(AudioGateway.detect(new byte[] {(byte) 0xFF, (byte) 0xFB, 0})).isEqualTo("audio/mpeg");
        assertThat(AudioGateway.detect(new byte[] {(byte) 0xFF, (byte) 0xF1, 0})).as("AAC").isNull();
        assertThat(AudioGateway.detect("<html>".getBytes())).isNull();
        files.forEach((content, extension) -> {
            gateway(FakeOpenAiAudio.KEY).transcribe("openai:whisper-1", content.getBytes(), "audio/webm");
            assertThat(api.calls.getLast().body()).contains(extension + "\"");
        });
        gateway(FakeOpenAiAudio.KEY).transcribe("openai:whisper-1", "x".getBytes(), "audio/mpeg");
        assertThat(api.calls.getLast().body()).contains(".mp3\"");
    }

    @Test
    void speaksWithTheModelAndTheVoice() {
        assertThat(gateway(FakeOpenAiAudio.KEY).speak("openai:tts-1", "nova", "Olá")).asString().isEqualTo(FakeOpenAiAudio.MP3);
        assertThat(api.calls.getFirst().route()).isEqualTo("speech");
        assertThat(api.calls.getFirst().body()).contains("tts-1").contains("nova").contains("Olá");
    }

    @Test
    void onlyTheOpenAiProviderWithAKey() {
        AudioGateway audio = gateway(FakeOpenAiAudio.KEY);
        audio.check("openai:any", "speech_model");
        for (String wrong : new String[] {"whisper-1", "openai:", "gemini:x"}) {
            assertThatThrownBy(() -> audio.check(wrong, "speech_model")).isInstanceOf(ValidationException.class).hasMessageContaining("speech_model");
        }
        assertThatThrownBy(() -> gateway("").check("openai:whisper-1", "x")).hasMessageContaining("not configured");
    }
}
