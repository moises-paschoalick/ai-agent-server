package ai.agent.media;

import java.util.Locale;

/** What a media file is; stored and shown in lower case. */
public enum MediaKind {
    IMAGE, AUDIO, DOCUMENT;

    public String value() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static MediaKind of(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }
}
