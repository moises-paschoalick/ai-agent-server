package ai.agent.support;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;

/** PDFs for tests, one page per argument: a text, {@link #SCAN} (only an image), {@link #LINES} (drawn, no text) or {@link #BLANK}. */
public final class Pdfs {

    public static final String SCAN = "<scan>";
    public static final String LINES = "<lines>";
    public static final String BLANK = "<blank>";

    private Pdfs() {
    }

    public static byte[] of(String... pages) {
        return build(null, pages);
    }

    public static byte[] protectedBy(String password, String... pages) {
        return build(password, pages);
    }

    public static String dataUrl(byte[] pdf) {
        return "data:application/pdf;base64," + Base64.getEncoder().encodeToString(pdf);
    }

    private static byte[] build(String password, String... pages) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (String text : pages) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    switch (text) {
                        case SCAN -> content.drawImage(JPEGFactory.createFromImage(document, picture()), 50, 300, 400, 300);
                        case LINES -> {
                            content.moveTo(100, 100);
                            content.lineTo(300, 500);
                            content.stroke();
                        }
                        case BLANK -> content.setLineWidth(1);
                        default -> {
                            content.beginText();
                            content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                            content.newLineAtOffset(50, 700);
                            content.showText(text);
                            content.endText();
                        }
                    }
                }
            }
            if (password != null) {
                document.protect(new StandardProtectionPolicy(password, password, new AccessPermission()));
            }
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BufferedImage picture() {
        BufferedImage image = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.ORANGE);
        graphics.fillRect(20, 20, 200, 100);
        graphics.dispose();
        return image;
    }
}
