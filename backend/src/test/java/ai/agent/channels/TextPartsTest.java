package ai.agent.channels;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextPartsTest {

    @Test
    void shortTextIsOnePart() {
        assertThat(TextParts.of("oi", 4096)).containsExactly("oi");
        assertThat(TextParts.of("a".repeat(4096), 4096)).hasSize(1);
        assertThat(TextParts.of("", 4096)).isEmpty();
    }

    @Test
    void longTextKeepsEveryCharacterInOrder() {
        String text = "uma linha de texto\n".repeat(500);
        List<String> parts = TextParts.of(text, 4096);
        assertThat(String.join("", parts)).isEqualTo(text);
        assertThat(parts).hasSizeGreaterThan(1).allSatisfy(p -> assertThat(p).hasSizeLessThanOrEqualTo(4096).endsWith("\n"));
        assertThat(TextParts.of("a".repeat(9000), 4096)).extracting(String::length).containsExactly(4096, 4096, 808);
    }

    @Test
    void neverCutsAnEmoji() {
        String text = "a".repeat(9) + "😀" + "b".repeat(5);
        List<String> parts = TextParts.of(text, 10);
        assertThat(parts).containsExactly("a".repeat(9), "😀" + "b".repeat(5));
    }
}
