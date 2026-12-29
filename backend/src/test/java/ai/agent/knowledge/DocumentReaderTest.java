package ai.agent.knowledge;

import ai.agent.errors.ValidationException;
import ai.agent.media.MediaException;
import ai.agent.support.Pdfs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static ai.agent.support.Pdfs.BLANK;
import static ai.agent.support.Pdfs.SCAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentReaderTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 13};

    private final DocumentReader reader = new DocumentReader();

    @AfterEach
    void close() {
        reader.close();
    }

    @Test
    void theContentTellsTheType() {
        assertThat(DocumentReader.mimeType("catalogo.pdf", Pdfs.of("Texto"))).isEqualTo("application/pdf");
        assertThat(DocumentReader.mimeType("catalogo.txt", Pdfs.of("Texto"))).isEqualTo("application/pdf");
        assertThat(DocumentReader.mimeType("FAQ.MD", utf8("# Dúvidas"))).isEqualTo("text/markdown");
        assertThat(DocumentReader.mimeType("faq.txt", utf8("Dúvidas"))).isEqualTo("text/plain");
        assertThat(DocumentReader.mimeType("Horários", utf8("Das 9h às 18h"))).isEqualTo("text/plain");
        assertThat(DocumentReader.mimeType("Tabela v1. Preços", utf8("Das 9h às 18h"))).isEqualTo("text/plain");
    }

    @Test
    void otherFilesAreRefused() {
        refused("catalogo.pdf", PNG, "not a PDF");
        refused("catalogo.txt", PNG, "UTF-8");
        refused("contrato.docx", new byte[]{'P', 'K', 3, 4}, "'.docx' are not supported");
        refused("latin.txt", "Dúvidas".getBytes(StandardCharsets.ISO_8859_1), "UTF-8");
        refused("utf16.txt", "Dúvidas".getBytes(StandardCharsets.UTF_16), "UTF-8");
        refused("zeros.txt", new byte[]{'a', 0, 'b'}, "not a text file");
        refused("vazio.txt", new byte[0], "empty");
        refused("branco.txt", utf8(" \n "), "no text");
    }

    @Test
    void textLosesTheBomAndTheWindowsLineEnds() {
        assertThat(reader.read("text/plain", utf8("\uFEFFUm\r\nDois\n")).pages())
                .containsExactly(new DocumentReader.Page(null, "Um\nDois"));
        assertThatThrownBy(() -> reader.read("text/plain", utf8("a".repeat(1_000_001))))
                .isInstanceOf(MediaException.class).hasMessageContaining("1000001 characters; the limit is 1000000");
    }

    @Test
    void pdfPagesKeepTheirNumberAndTheScannedOnesAreListed() {
        DocumentReader.Content content = reader.read("application/pdf", Pdfs.of("Primeira parte", SCAN, BLANK, "Quarta parte", SCAN));
        assertThat(content.pages()).extracting(DocumentReader.Page::number).containsExactly(1, 4);
        assertThat(content.skippedPages()).containsExactly(2, 5);
        assertThatThrownBy(() -> reader.read("application/pdf", Pdfs.of(SCAN, SCAN))).hasMessageContaining("scanned");
        assertThatThrownBy(() -> reader.read("application/pdf", Pdfs.of(BLANK))).hasMessageContaining("no text");
    }

    private static void refused(String name, byte[] bytes, String reason) {
        assertThatThrownBy(() -> DocumentReader.mimeType(name, bytes)).isInstanceOf(ValidationException.class).hasMessageContaining(reason);
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
