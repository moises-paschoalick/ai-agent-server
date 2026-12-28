package ai.agent.channels;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WhatsAppTextTest {

    private static String format(String markdown) {
        return String.join("|", WhatsAppText.ofMarkdown(markdown));
    }

    @Test
    void marks() {
        assertThat(format("**Pedido A-1001**: pago")).isEqualTo("*Pedido A-1001*: pago");
        assertThat(format("*um* _dois_ ~~três~~ `x = 1`")).isEqualTo("_um_ _dois_ ~três~ `x = 1`");
        assertThat(format("***tudo***")).isIn("_*tudo*_", "*_tudo_*");
        assertThat(format("```sql\nselect 1;\n-- ~~\n```")).isEqualTo("```select 1;\n-- ~~```");
        assertThat(format("2 * 3 = 6")).isEqualTo("2 * 3 = 6");
    }

    @Test
    void blocks() {
        assertThat(format("# Título com **ênfase**\n\ntexto")).isEqualTo("*Título com ênfase*\n\ntexto");
        assertThat(format("- um\n- **dois**")).isEqualTo("• um\n• *dois*");
        assertThat(format("1. um\n2. dois")).isEqualTo("1. um\n2. dois");
        assertThat(format("> a\n> b")).isEqualTo("> a\n> b");
        assertThat(format("**a\nb**")).isEqualTo("*a*\n*b*");
    }

    @Test
    void links() {
        assertThat(format("veja [o site](https://a.com/x)")).isEqualTo("veja o site (https://a.com/x)");
        assertThat(format("**[o site](https://a.com)**")).contains("o site").contains("(https://a.com)");
        assertThat(format("[https://a.com](https://a.com)")).isEqualTo("https://a.com");
    }

    @Test
    void longAnswersAreCutAndFormattingGoesOn() {
        assertThat(WhatsAppText.ofMarkdown("a".repeat(9000))).extracting(String::length).containsExactly(4096, 4096, 808);

        List<String> bold = WhatsAppText.ofMarkdown("**" + "palavra ".repeat(1000) + "fim**");
        assertThat(bold).allSatisfy(part -> assertThat(part.strip()).hasSizeLessThanOrEqualTo(4096).startsWith("*").endsWith("*"));
        assertThat(String.join("", bold).replace("*", "")).isEqualTo("palavra ".repeat(1000) + "fim");

        assertThat(WhatsAppText.ofMarkdown("**a** ".repeat(2000))).allSatisfy(part -> assertThat(part).hasSizeLessThanOrEqualTo(4096));
        assertThat(WhatsAppText.plain("**a**")).containsExactly("**a**");
    }
}
