package ai.agent.memory;

import ai.agent.media.MediaKind;

/** An audio or PDF of a user message: the original is in the media store, and {@code text} is what was read from it. */
public record MessageFile(String name, MediaKind kind, String mimeType, String mediaId, String text) {

    private static final int MAX_NAME = 100;

    /** In one line, so a name cannot pass for text of the message. */
    public static String cleanName(String name) {
        String clean = name == null ? "" : name.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]+", " ").strip();
        return clean.isEmpty() ? "file" : clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME) : clean;
    }

    /** What the assistant gets: {@code message} (may be empty) followed by the text of the file. */
    public static String append(String message, String name, String text) {
        String file = "[File sent by the user: " + name + "]\n" + text;
        return message == null || message.isBlank() ? file : message + "\n\n" + file;
    }
}
