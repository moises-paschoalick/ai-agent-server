package ai.agent.knowledge;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkerTest {

    @Test
    void respectsTheSizeAndRepeatsTheEndOfTheLastOne() {
        String text = IntStream.range(0, 400).mapToObj(i -> "A regra número " + i + " vale para a loja.").collect(Collectors.joining(" "));

        List<Chunker.Piece> pieces = Chunker.split(List.of(new DocumentReader.Page(null, text)), 200, 50);

        assertThat(pieces).hasSizeGreaterThan(10).allSatisfy(p -> assertThat(p.tokens()).isBetween(1, 200));
        for (int i = 0; i < 400; i++) {
            String rule = "número " + i + " vale";
            assertThat(pieces).anySatisfy(p -> assertThat(p.text()).contains(rule));
        }
        for (int i = 1; i < pieces.size(); i++) {
            String start = pieces.get(i).text().substring(0, 30);
            assertThat(pieces.get(i - 1).text()).contains(start);
            String repeated = pieces.get(i - 1).text().substring(pieces.get(i - 1).text().lastIndexOf(start));
            assertThat(repeated.length()).as("up to about 50 tokens").isLessThan(300);
        }
    }

    @Test
    void aChunkNeverCrossesPages() {
        List<Chunker.Piece> pieces = Chunker.split(List.of(new DocumentReader.Page(1, "Preços"),
                new DocumentReader.Page(4, "Prazo de troca. ".repeat(100))), 100, 20);

        assertThat(pieces.getFirst()).isEqualTo(new Chunker.Piece(1, "Preços", pieces.getFirst().tokens()));
        assertThat(pieces.subList(1, pieces.size())).hasSizeGreaterThan(1).allSatisfy(p -> assertThat(p.page()).isEqualTo(4));
    }

    @Test
    void textWithoutSpacesIsSplitToo() {
        assertThat(Chunker.split(List.of(new DocumentReader.Page(null, "x9".repeat(5000))), 100, 0))
                .hasSizeGreaterThan(5).allSatisfy(p -> assertThat(p.tokens()).isLessThanOrEqualTo(100));
    }
}
