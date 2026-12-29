package ai.agent.knowledge;

import ai.agent.errors.ValidationException;
import ai.agent.media.MediaException;
import ai.agent.media.PdfReader;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What the bases accept (PDF, TXT and Markdown, told by the content) and the text of each file. */
class DocumentReader implements AutoCloseable {

    static final String PDF = "application/pdf";
    static final String MARKDOWN = "text/markdown";
    static final String TEXT = "text/plain";
    static final int MAX_PAGES = 500;
    static final int MAX_CHARACTERS = 1_000_000;

    private static final Duration PDF_LIMIT = Duration.ofMinutes(2);
    /** Where a PDF may start: some have other bytes before the header. */
    private static final int PDF_HEADER_WITHIN = 1024;
    private static final String ACCEPTED = "Send a PDF, TXT or Markdown file.";

    /** {@code number} is null out of PDFs. */
    record Page(Integer number, String text) {}

    /** {@code skippedPages}: the numbers of the pages that are images, without text to index. */
    record Content(List<Page> pages, List<Integer> skippedPages) {}

    private final PdfReader pdfs = new PdfReader(PDF_LIMIT);

    /** The type of the file; 400 when it is not accepted. */
    static String mimeType(String name, byte[] bytes) {
        if (bytes.length == 0) {
            throw new ValidationException("The file is empty.", "file");
        }
        if (isPdf(bytes)) {
            return PDF;
        }
        String extension = extension(name);
        String type = switch (extension) {
            case "md", "markdown" -> MARKDOWN;
            case "txt", "" -> TEXT;
            case "pdf" -> throw new ValidationException("'" + name + "' is not a PDF. " + ACCEPTED, "file");
            default -> throw new ValidationException("Files of type '." + extension + "' are not supported. " + ACCEPTED, "file");
        };
        requireText(name, bytes);
        return type;
    }

    /** 400 when a file, or a text someone pasted, has no text to index. */
    static void requireText(String name, byte[] bytes) {
        String text;
        try {
            text = decode(bytes);
        } catch (CharacterCodingException e) {
            throw new ValidationException("'" + name + "' is not text in UTF-8. " + ACCEPTED, "file");
        }
        if (text.indexOf('\0') >= 0) {
            throw new ValidationException("'" + name + "' is not a text file. " + ACCEPTED, "file");
        }
        if (text.isBlank()) {
            throw new ValidationException("The file has no text.", "file");
        }
    }

    /** Throws {@link MediaException}, with a message to show, when there is nothing to index or a limit was passed. */
    Content read(String mimeType, byte[] bytes) {
        if (!PDF.equals(mimeType)) {
            return new Content(List.of(new Page(null, text(bytes))), List.of());
        }
        List<PdfReader.Page> read = pdfs.readPages(bytes, MAX_PAGES, MAX_CHARACTERS);
        List<Page> pages = new ArrayList<>();
        List<Integer> scanned = new ArrayList<>();
        for (int i = 0; i < read.size(); i++) {
            // PostgreSQL does not store the character 0, and some PDFs give it
            String text = read.get(i).text().replace("\0", "").strip();
            if (read.get(i).scanned()) {
                scanned.add(i + 1);
            } else if (!text.isEmpty()) {
                pages.add(new Page(i + 1, text));
            }
        }
        if (pages.isEmpty()) {
            throw new MediaException(!scanned.isEmpty()
                    ? "The PDF is scanned: its pages are images, without text to index."
                    : "The PDF has no text to index.");
        }
        return new Content(pages, scanned);
    }

    @Override
    public void close() {
        pdfs.destroy();
    }

    private static String text(byte[] bytes) {
        String text;
        try {
            text = decode(bytes);
        } catch (CharacterCodingException e) {
            throw new MediaException("The file is not text in UTF-8.");
        }
        if (text.length() > MAX_CHARACTERS) {
            throw new MediaException("The document has " + text.length() + " characters; the limit is " + MAX_CHARACTERS + ".");
        }
        return text.strip();
    }

    private static String decode(byte[] bytes) throws CharacterCodingException {
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        return (text.startsWith("\uFEFF") ? text.substring(1) : text).replace("\r\n", "\n");
    }

    private static boolean isPdf(byte[] bytes) {
        return new String(bytes, 0, Math.min(bytes.length, PDF_HEADER_WITHIN), StandardCharsets.ISO_8859_1).contains("%PDF-");
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return extension.contains(" ") ? "" : extension; // "Tabela v1. Preços" has none
    }
}
