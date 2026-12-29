package ai.agent.channels;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class OggDurationTest {

    /** A voice note of this length, with only what tells it. */
    static byte[] voice(Duration length) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(page(0, "OpusHead"));
        out.writeBytes(page(length.toMillis() * 48, "audio"));
        out.writeBytes(page(-1, "audio"));
        return out.toByteArray();
    }

    private static byte[] page(long samples, String content) {
        return ByteBuffer.allocate(27 + content.length()).order(ByteOrder.LITTLE_ENDIAN)
                .put("OggS".getBytes()).put((byte) 0).put((byte) 0).putLong(samples).put(new byte[13]).put(content.getBytes()).array();
    }

    @Test
    void comesFromTheLastPageThatTellsIt() {
        assertThat(OggDuration.of(voice(Duration.ofSeconds(754)))).isEqualTo(Duration.ofSeconds(754));
    }

    @Test
    void otherContentHasNone() {
        assertThat(OggDuration.of("OggS".getBytes())).isNull();
        assertThat(OggDuration.of(new byte[0])).isNull();
        assertThat(OggDuration.of("ID3 mp3 qualquer coisa mais comprida".getBytes())).isNull();
    }
}
