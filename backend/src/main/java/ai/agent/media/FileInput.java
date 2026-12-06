package ai.agent.media;

import ai.agent.errors.ValidationException;
import ai.agent.llm.AudioGateway;
import ai.agent.memory.MessageFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** An audio or PDF of a POST /chat, already checked. The content, not the declared type, says what it is. */
public record FileInput(String name, MediaKind kind, String mimeType, byte[] bytes) {

    /** As the client sends it: {@code data} is a base64 data URL. */
    public record Upload(String name, String data) {}

    public static final int MAX_FILES = 4;
    /** Files and images of one message. */
    public static final int MAX_TOTAL_BYTES = 20 * 1024 * 1024;

    private static final String MARK = ";base64,";
    private static final String PARAM = "files";

    /** {@code otherBytes}: size of the images of the same message. */
    public static List<FileInput> parse(List<Upload> uploads, long otherBytes) {
        if (uploads == null || uploads.isEmpty()) {
            return List.of();
        }
        if (uploads.size() > MAX_FILES) {
            throw new ValidationException("A message accepts at most " + MAX_FILES + " files.", PARAM);
        }
        List<FileInput> files = new ArrayList<>();
        long total = otherBytes;
        for (Upload upload : uploads) {
            FileInput file = parse(upload);
            files.add(file);
            total += file.bytes().length;
        }
        if (total > MAX_TOTAL_BYTES) {
            throw new ValidationException("The files and images of a message must have at most " + megabytes(MAX_TOTAL_BYTES) + " in total.", PARAM);
        }
        return List.copyOf(files);
    }

    private static FileInput parse(Upload upload) {
        String data = upload == null || upload.data() == null ? "" : upload.data();
        int mark = data.indexOf(MARK);
        if (!data.startsWith("data:") || mark < 0) {
            throw new ValidationException("Each file needs a name and its data as a data URL (data:application/pdf;base64,...).", PARAM);
        }
        String name = MessageFile.cleanName(upload.name());
        byte[] bytes;
        try {
            bytes = Base64.getMimeDecoder().decode(data.substring(mark + MARK.length()));
        } catch (IllegalArgumentException e) {
            throw new ValidationException(name + ": the data is not valid base64.", PARAM);
        }
        MediaKind kind = isPdf(bytes) ? MediaKind.DOCUMENT : AudioGateway.detect(bytes) != null ? MediaKind.AUDIO : null;
        if (kind == null) {
            throw new ValidationException(name + ": only PDF and audio (MP3, M4A, OGG, WAV, WebM or FLAC) are accepted.", PARAM);
        }
        int max = kind == MediaKind.AUDIO ? MediaReader.MAX_AUDIO_BYTES : MediaReader.MAX_PDF_BYTES;
        if (bytes.length > max) {
            throw new ValidationException(name + ": the limit is " + megabytes(max) + ".", PARAM);
        }
        return new FileInput(name, kind, MediaReader.storedType(kind, bytes, null), bytes);
    }

    private static boolean isPdf(byte[] bytes) {
        return new String(bytes, 0, Math.min(bytes.length, 1024), StandardCharsets.ISO_8859_1).contains("%PDF-");
    }

    private static String megabytes(int bytes) {
        return bytes / (1024 * 1024) + " MB";
    }
}
