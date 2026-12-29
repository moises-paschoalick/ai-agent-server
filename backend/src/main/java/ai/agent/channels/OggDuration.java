package ai.agent.channels;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Length of an Ogg Opus audio, the format of the voice notes: WhatsApp does not tell it. */
final class OggDuration {

    private static final int HEADER = 27;
    private static final long OPUS_RATE = 48_000;

    private OggDuration() {
    }

    /** From the position of the last page; null when the content is not Ogg Opus. */
    static Duration of(byte[] bytes) {
        if (!at(bytes, 0, "OggS") || !new String(bytes, 0, Math.min(bytes.length, 128), StandardCharsets.ISO_8859_1).contains("OpusHead")) {
            return null;
        }
        for (int i = bytes.length - HEADER; i >= 0; i--) {
            if (at(bytes, i, "OggS")) {
                long samples = ByteBuffer.wrap(bytes, i + 6, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
                if (samples >= 0) { // -1: no packet ends in this page
                    return Duration.ofMillis(samples / (OPUS_RATE / 1000));
                }
            }
        }
        return null;
    }

    private static boolean at(byte[] bytes, int index, String text) {
        if (index + text.length() > bytes.length) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (bytes[index + i] != text.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
