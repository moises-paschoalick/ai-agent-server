package ai.agent.dto;

import ai.agent.media.FileInput;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Body of POST /chat. {@code images} are base64 data URLs and {@code files} are audios and PDFs
 * (name and data URL), read by {@code transcription_model} and, for scanned pages, {@code image_model}; a message needs
 * a prompt, an image or a file. With {@code assistant_id}, this message runs with that assistant (as a /v1
 * run does); without it, with the global prompt, model and tools. {@code stream: true} answers
 * with server-sent events.
 */
public record ChatPromptRequest(@JsonProperty("conversation_id") String conversationId, String prompt,
                                @JsonProperty("assistant_id") String assistantId, Boolean stream,
                                List<String> images, List<FileInput.Upload> files,
                                @JsonProperty("transcription_model") String transcriptionModel,
                                @JsonProperty("image_model") String imageModel) {

    public boolean streaming() {
        return Boolean.TRUE.equals(stream);
    }
}
