package ai.agent.tools.internal;

import ai.agent.media.MediaKind;

/** A file an internal tool produced, not stored yet. */
public record GeneratedMedia(MediaKind kind, String mimeType, byte[] bytes) {
}
