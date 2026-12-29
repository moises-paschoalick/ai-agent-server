package ai.agent.channels;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebReplyTest {

    @Test
    void answerWithoutBlockHasNoOptions() {
        WebReply reply = WebReply.parse("  O prazo é de **5 dias úteis**.  ");

        assertThat(reply.text()).isEqualTo("O prazo é de **5 dias úteis**.");
        assertThat(reply.options()).isEmpty();
    }

    @Test
    void blockBecomesOptionsAndLeavesTheText() {
        WebReply reply = WebReply.parse("""
                Posso ajudar com o seu pedido.

                ```options
                - Rastrear pedido
                - Trocar produto
                * Falar com atendente
                ```
                """);

        assertThat(reply.text()).isEqualTo("Posso ajudar com o seu pedido.");
        assertThat(reply.options()).containsExactly("Rastrear pedido", "Trocar produto", "Falar com atendente");
    }

    @Test
    void numberedAndUnclosedBlock() {
        WebReply reply = WebReply.parse("Escolha:\n```options\n1. Sim\n2) Não\n");

        assertThat(reply.text()).isEqualTo("Escolha:");
        assertThat(reply.options()).containsExactly("Sim", "Não");
    }

    @Test
    void atMostSixDistinctOptionsFromTheLastBlock() {
        WebReply reply = WebReply.parse("""
                ```options
                - antiga
                ```
                Texto
                ```options
                - a
                - a
                - b
                - c
                - d
                - e
                - f
                - g
                ```""");

        assertThat(reply.options()).containsExactly("a", "b", "c", "d", "e", "f");
        assertThat(reply.text()).contains("Texto").contains("antiga");
    }

    @Test
    void otherCodeBlocksAreKept() {
        WebReply reply = WebReply.parse("Use:\n```bash\ncurl x\n```");

        assertThat(reply.text()).isEqualTo("Use:\n```bash\ncurl x\n```");
        assertThat(reply.options()).isEmpty();
    }

    @Test
    void emptyAnswer() {
        assertThat(WebReply.parse(null).text()).isEmpty();
        assertThat(WebReply.parse("   ").options()).isEmpty();
    }
}
