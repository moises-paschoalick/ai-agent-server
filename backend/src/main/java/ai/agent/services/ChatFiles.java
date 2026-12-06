package ai.agent.services;

import ai.agent.engine.LlmFailures;
import ai.agent.engine.RunOutcome;
import ai.agent.errors.ApiException;
import ai.agent.errors.ValidationException;
import ai.agent.media.FileInput;
import ai.agent.media.MediaException;
import ai.agent.media.MediaKind;
import ai.agent.media.MediaReader;
import ai.agent.media.MediaStore;
import ai.agent.memory.MessageFile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** The audios and PDFs of a chat message: read before the assistant is called and stored with the message. */
@Component
public class ChatFiles {

    /** Files with the models that read them; {@code imageModel} may be null. */
    public record Request(List<FileInput> files, String transcriptionModel, String imageModel) {
        public static final Request NONE = new Request(List.of(), null, null);
    }

    record ReadFile(FileInput file, String text) {}

    private final MediaReader reader;
    private final MediaStore media;

    public ChatFiles(MediaReader reader, MediaStore media) {
        this.reader = reader;
        this.media = media;
    }

    /** The files with usable models, or 400. */
    public Request check(List<FileInput> files, String transcriptionModel, String imageModel) {
        if (files.isEmpty()) {
            return Request.NONE;
        }
        String transcription = blankToNull(transcriptionModel);
        String image = blankToNull(imageModel);
        if (transcription != null) {
            reader.checkAudioModel(transcription, "transcription_model");
        } else if (files.stream().anyMatch(f -> f.kind() == MediaKind.AUDIO)) {
            throw new ValidationException("transcription_model is required to send audio", "transcription_model");
        }
        if (image != null) {
            reader.checkImageModel(image, "image_model");
        }
        return new Request(files, transcription, image);
    }

    List<ReadFile> read(Request request, String threadId, String assistantId) {
        MediaReader.Scope scope = new MediaReader.Scope(threadId, assistantId, null);
        List<ReadFile> read = new ArrayList<>();
        for (FileInput file : request.files()) {
            try {
                read.add(new ReadFile(file, file.kind() == MediaKind.AUDIO
                        ? reader.transcribe(request.transcriptionModel(), file.bytes(), file.mimeType(), scope)
                        : reader.readPdf(request.imageModel(), file.bytes(), scope)));
            } catch (MediaException e) {
                throw failure(file.name() + ": " + e.getMessage(), e.getModelFailure());
            }
        }
        return read;
    }

    List<MessageFile> store(String threadId, List<ReadFile> files) {
        return files.stream().map(r -> new MessageFile(r.file().name(), r.file().kind(), r.file().mimeType(),
                media.save(threadId, r.file().kind(), r.file().mimeType(), r.file().bytes()).id(), r.text())).toList();
    }

    private static ApiException failure(String message, String modelFailure) {
        return modelFailure == null ? new ValidationException(message, "files")
                : LlmFailures.toApiException(new RunOutcome.FailedOutcome(modelFailure, message, null));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
