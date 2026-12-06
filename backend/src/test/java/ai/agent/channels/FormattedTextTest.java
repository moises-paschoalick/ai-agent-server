package ai.agent.channels;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FormattedTextTest {

    /** "type:formatted text" of each entity. */
    private static List<String> formats(FormattedText t) {
        return t.entities().stream().map(e -> e.type() + ":" + t.text().substring(e.offset(), e.offset() + e.length())).toList();
    }

    @Test
    void inlineFormatting() {
        FormattedText t = FormattedText.ofMarkdown("😀 O pedido **A-1001** está *enviado*, veja `get_order` e **_tudo_**.");
        assertThat(t.text()).isEqualTo("😀 O pedido A-1001 está enviado, veja get_order e tudo.");
        assertThat(formats(t)).containsExactly("bold:A-1001", "italic:enviado", "code:get_order", "bold:tudo", "italic:tudo");
        assertThat(t.entities().getFirst().offset()).isEqualTo(12);
    }

    @Test
    void blocksKeepTheLinesOfTheOriginal() {
        FormattedText t = FormattedText.ofMarkdown("""
                ## Café da manhã
                Escolha:
                - **Ovos**
                - Frutas
                  - banana
                  - maçã

                1. Um

                2. Dois

                > Beba água

                ```java
                int a = 1;

                int b = 2;
                ```
                ---
                Fim""");
        assertThat(t.text()).isEqualTo("""
                Café da manhã
                Escolha:
                • Ovos
                • Frutas
                  • banana
                  • maçã

                1. Um

                2. Dois

                Beba água

                int a = 1;

                int b = 2;
                ———
                Fim""");
        assertThat(formats(t)).containsExactly("bold:Café da manhã", "bold:Ovos", "blockquote:Beba água", "pre:int a = 1;\n\nint b = 2;");
        assertThat(t.entities().getLast().language()).isEqualTo("java");
    }

    @Test
    void links() {
        FormattedText t = FormattedText.ofMarkdown("Veja [o site](https://example.com/a) ou [local](/x).");
        assertThat(t.text()).isEqualTo("Veja o site ou local (/x).");
        assertThat(t.entities()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo("text_link");
            assertThat(e.url()).isEqualTo("https://example.com/a");
        });
    }

    @Test
    void whatIsNotMarkupStaysAsWritten() {
        for (String text : List.of("2 * 3 * 4 = 24", "campo nome_de_campo aqui", "um **sem fim", "<b>html</b> e a < b", "a\n\nb", "a\nb",
                "| a | b |\n| --- | --- |\n| 1 | 2 |", "[a]: https://example.com")) {
            assertThat(FormattedText.ofMarkdown(text)).isEqualTo(FormattedText.plain(text));
        }
    }

    @Test
    void formattingCutByAPartGoesOnInTheNext() {
        List<FormattedText> parts = FormattedText.ofMarkdown("ab **" + "c".repeat(12) + "** d").split(10);
        assertThat(parts).extracting(FormattedText::text).containsExactly("ab ccccccc", "ccccc d");
        assertThat(parts).extracting(FormattedTextTest::formats).containsExactly(List.of("bold:ccccccc"), List.of("bold:ccccc"));
    }
}
