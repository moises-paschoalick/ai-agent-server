package ai.agent.media;

import ai.agent.support.Pdfs;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.zip.DeflaterOutputStream;

import static ai.agent.support.Pdfs.BLANK;
import static ai.agent.support.Pdfs.LINES;
import static ai.agent.support.Pdfs.SCAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfReaderTest {

    private final PdfReader reader = new PdfReader();
    private final List<byte[]> drawn = new ArrayList<>();
    private final Function<byte[], String> model = page -> {
        drawn.add(page);
        return "lido " + drawn.size();
    };

    @AfterEach
    void close() {
        reader.destroy();
    }

    private static String[] repeat(String page, int times) {
        String[] pages = new String[times];
        Arrays.fill(pages, page);
        return pages;
    }

    private void fails(byte[] pdf, Function<byte[], String> model, String reason) {
        assertThatThrownBy(() -> reader.read(pdf, model)).isInstanceOf(MediaException.class).hasMessageContaining(reason);
    }

    @Test
    void textOfEachPageWithItsNumberAndNoModel() {
        assertThat(reader.read(Pdfs.of("Primeira parte", BLANK, "Total: 5"), model)).isEqualTo("[Page 1]\nPrimeira parte\n\n[Page 3]\nTotal: 5");
        assertThat(drawn).isEmpty();
    }

    @Test
    void pagesWithoutTextAreDrawnForTheModel() throws Exception {
        assertThat(reader.read(Pdfs.of("Contrato de aluguel", SCAN, LINES), model))
                .isEqualTo("[Page 1]\nContrato de aluguel\n\n[Page 2]\nlido 1\n\n[Page 3]\nlido 2");
        BufferedImage page = ImageIO.read(new ByteArrayInputStream(drawn.getFirst()));
        assertThat(Math.max(page.getWidth(), page.getHeight())).isBetween(1990, 2000);
    }

    @Test
    void withoutAModelTheScannedPagesAreNamed() {
        assertThat(reader.read(Pdfs.of("Contrato de aluguel", SCAN), null)).contains("Contrato de aluguel").contains("[Page 2: scanned, not read");
        fails(Pdfs.of(SCAN, SCAN), null, "choose a model");
    }

    @Test
    void limitsAreCheckedBeforeAnyModelCall() {
        fails(Pdfs.of(repeat("Texto da página", 101)), model, "101 pages; the limit is 100");
        fails(Pdfs.of(repeat(SCAN, 11)), model, "more than 10 scanned pages");
        assertThat(drawn).isEmpty();
        assertThat(reader.read(Pdfs.of(repeat(SCAN, 10)), model)).endsWith("[Page 10]\nlido 10");
    }

    @Test
    void longTextIsCutAndWhatIsAfterItIsNotPaidFor() {
        String[] pages = repeat("palavra ".repeat(500), 31);
        pages[30] = SCAN;
        String text = reader.read(Pdfs.of(pages), model);
        assertThat(text).hasSizeBetween(PdfReader.MAX_TEXT, PdfReader.MAX_TEXT + 100).endsWith("the rest was cut here.]");
        assertThat(drawn).isEmpty();
    }

    @Test
    void filesThatCannotBeOpenedSayWhy() {
        fails(Pdfs.protectedBy("segredo", "Texto"), model, "protected by a password");
        byte[] whole = Pdfs.of("Texto");
        fails(Arrays.copyOf("%PDF-1.7 quebrado".getBytes(), 200), model, "damaged");
        assertThat(reader.read(whole, model)).contains("Texto");
        fails(Pdfs.of(BLANK), model, "nothing to read");
    }

    @Test
    void aSlowFileIsAbandonedAndTheOthersAreRead() {
        PdfReader hasty = new PdfReader(Duration.ofNanos(1));
        assertThatThrownBy(() -> hasty.read(Pdfs.of("Texto"), model)).hasMessageContaining("too long");
        hasty.destroy();
        assertThat(reader.read(Pdfs.of("Texto"), model)).contains("Texto");
    }

    @Test
    void theTimeOfTheModelDoesNotCount() {
        PdfReader brief = new PdfReader(Duration.ofSeconds(4));
        assertThat(brief.read(Pdfs.of(SCAN, SCAN), page -> {
            try {
                Thread.sleep(2500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "lido";
        })).endsWith("[Page 2]\nlido");
        brief.destroy();
    }

    @Test
    void enormousPagesAndImagesDoNotUseUpTheMemory() throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(new PDRectangle(5_000_000, 5_000_000));
            document.addPage(page);
            PDStream image = new PDStream(document, new ByteArrayInputStream(new byte[10]), COSName.FLATE_DECODE);
            image.getCOSObject().setItem(COSName.SUBTYPE, COSName.IMAGE);
            image.getCOSObject().setInt(COSName.WIDTH, 60_000);
            image.getCOSObject().setInt(COSName.HEIGHT, 60_000);
            PDResources resources = new PDResources();
            page.setResources(resources);
            resources.getCOSObject().setItem(COSName.XOBJECT, new COSDictionary());
            resources.getCOSObject().getCOSDictionary(COSName.XOBJECT).setItem("Im0", image);
            document.save(out);
            fails(out.toByteArray(), model, "too large");
        }
        assertThat(drawn).isEmpty();
    }

    @Test
    void contentThatInflatesTooMuchIsRefused() throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
COSStream stream = document.getDocument().createCOSStream();
            stream.setItem(COSName.FILTER, COSName.FLATE_DECODE);
            try (OutputStream compressed = new DeflaterOutputStream(stream.createRawOutputStream())) {
                byte[] spaces = new byte[1024 * 1024];
                Arrays.fill(spaces, (byte) ' ');
                for (int i = 0; i < 200; i++) {
                    compressed.write(spaces);
                }
            }
            page.setContents(List.of(new PDStream(stream))); // in a list, PDFBox decompresses it in memory
            document.save(out);
            assertThat(out.size()).isLessThan(MediaReader.MAX_PDF_BYTES);
            assertThatThrownBy(() -> reader.read(out.toByteArray(), model)).isInstanceOf(MediaException.class).hasMessageContaining("too large");
        }
        assertThat(reader.read(Pdfs.of("Texto"), model)).contains("Texto");
    }

    @Test
    void pagesAreGivenWholeWithTheLimitsOfTheCaller() {
        List<PdfReader.Page> pages = reader.readPages(Pdfs.of("Contrato de aluguel", SCAN, BLANK, LINES), 500, 1000);
        assertThat(pages).extracting(PdfReader.Page::scanned).containsExactly(false, true, false, true);
        assertThat(pages.getFirst().text().strip()).isEqualTo("Contrato de aluguel");

        assertThat(reader.readPages(Pdfs.of(repeat("Texto da página", 101)), 101, 100_000)).hasSize(101);
        assertThatThrownBy(() -> reader.readPages(Pdfs.of(repeat("Texto da página", 501)), 500, 100_000))
                .hasMessageContaining("501 pages; the limit is 500");
        assertThatThrownBy(() -> reader.readPages(Pdfs.of("a".repeat(60), "b".repeat(60)), 500, 100))
                .hasMessageContaining("more than 100 characters");
        assertThatThrownBy(() -> reader.readPages(Pdfs.protectedBy("segredo", "Texto"), 500, 100)).hasMessageContaining("password");
    }
}
