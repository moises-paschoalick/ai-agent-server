package ai.agent.media;

import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.io.ScratchFile;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

/**
 * The text of a PDF, page by page; pages without text are drawn and given to a model. The files come from
 * anyone, so the work has its own few threads and a time limit: a hostile file holds one of them at most.
 */
@Slf4j
@Component
public class PdfReader implements DisposableBean {

    static final int MAX_PAGES = 100;
    static final int MAX_SCANNED_PAGES = 10;
    static final int MAX_TEXT = 100_000;

    private static final int WORKERS = 2;
    private static final long MAX_SCRATCH_BYTES = 200L * 1024 * 1024;
    /** Fewer visible characters than this, over an image, are a page number or a stamp: the page is scanned. */
    private static final int MIN_TEXT = 10;
    private static final int PAGE_PIXELS = 2000;
    private static final float MAX_SCALE = 300 / 72f;
    private static final float BLANK_CHECK_SCALE = 0.25f;
    private static final long MAX_IMAGE_PIXELS = 100_000_000;
    private static final int MAX_FORM_DEPTH = 5;

    static {
        PdfInflationLimit.install();
    }

    /** A scanned page has no text to use: what is there, if anything, is a page number or a stamp. */
    public record Page(String text, boolean scanned) {}

    private final ExecutorService workers = Executors.newFixedThreadPool(WORKERS, Thread.ofPlatform().daemon().name("pdf-", 0).factory());
    private final Duration limit;

    @Autowired
    public PdfReader() {
        this(Duration.ofSeconds(30));
    }

    /** With its own threads and time, apart from the reader of the chat. */
    public PdfReader(Duration limit) {
        this.limit = limit;
    }

    @Override
    public void destroy() {
        workers.shutdownNow();
    }

    /** {@code scannedPage} gives the text of a page drawn as JPEG; null when nothing can read it. */
    String read(byte[] bytes, Function<byte[], String> scannedPage) {
        Document document = new Document(bytes);
        try {
            List<Page> pages = document.step(() -> document.open(scannedPage != null, MAX_PAGES, Integer.MAX_VALUE));
            return assemble(document, pages, scannedPage);
        } finally {
            document.close();
        }
    }

    /** The text of every page, whole: a document over a limit is refused, never cut. Scanned pages are not read. */
    public List<Page> readPages(byte[] bytes, int maxPages, int maxCharacters) {
        Document document = new Document(bytes);
        try {
            return document.step(() -> document.open(false, maxPages, maxCharacters));
        } finally {
            document.close();
        }
    }

    private static String assemble(Document document, List<Page> pages, Function<byte[], String> scannedPage) {
        StringBuilder out = new StringBuilder();
        boolean found = false;
        boolean unread = false;
        boolean cut = false;
        for (int i = 0; i < pages.size(); i++) {
            if (out.length() > MAX_TEXT) {
                break; // what is left would be cut, so it is not paid for
            }
            int index = i;
            String text = pages.get(i).text();
            if (pages.get(i).scanned()) {
                if (scannedPage == null) {
                    unread = true;
                    out.append("[Page ").append(i + 1).append(": scanned, not read because there is no model to read images]\n\n");
                    continue;
                }
                text = scannedPage.apply(document.step(() -> document.draw(index)));
            }
            if (text != null && !text.isBlank()) {
                found = true;
                out.append("[Page ").append(i + 1).append("]\n").append(text.strip()).append("\n\n");
            }
        }
        if (!found) {
            throw new MediaException(unread ? "The PDF is scanned: choose a model that reads images to read it." : "The PDF has nothing to read.");
        }
        String text = out.toString().strip();
        if (text.length() > MAX_TEXT) {
            int end = Character.isHighSurrogate(text.charAt(MAX_TEXT - 1)) ? MAX_TEXT - 1 : MAX_TEXT;
            return text.substring(0, end) + "\n\n[The document is longer: the rest was cut here.]";
        }
        return text;
    }

    /** An open file. Its steps run one at a time on a worker, sharing the time limit; model calls happen between them. */
    private final class Document {

        private final byte[] bytes;
        private PDDocument pdf;
        private long left = limit.toNanos();
        private volatile boolean abandoned;
        private CompletableFuture<?> last = CompletableFuture.completedFuture(null);

        Document(byte[] bytes) {
            this.bytes = bytes;
        }

        <T> T step(Callable<T> work) {
            long start = System.nanoTime();
            CompletableFuture<T> result = CompletableFuture.supplyAsync(() -> {
                try {
                    if (abandoned) {
                        throw new IllegalStateException("Abandoned");
                    }
                    return work.call();
                } catch (Exception e) {
                    throw new CompletionException(e);
                }
            }, workers);
            last = result;
            try {
                T value = result.get(left, TimeUnit.NANOSECONDS);
                if (System.nanoTime() - start > left) {
                    // It may end before the wait starts: the time it took still counts.
                    throw new TimeoutException();
                }
                return value;
            } catch (TimeoutException e) {
                abandoned = true;
                throw new MediaException("The PDF takes too long to process.");
            } catch (InterruptedException e) {
                abandoned = true;
                Thread.currentThread().interrupt();
                throw new MediaException("The reading was interrupted.");
            } catch (ExecutionException e) {
                throw failure(e.getCause());
            } finally {
                left -= System.nanoTime() - start;
            }
        }

        private static MediaException failure(Throwable cause) {
            if (cause instanceof MediaException known) {
                return known;
            }
            if (cause instanceof InvalidPasswordException) {
                return new MediaException("The PDF is protected by a password.");
            }
            log.info("A PDF could not be read: {}", cause.getClass().getSimpleName());
            return new MediaException(cause instanceof OutOfMemoryError || cause instanceof PdfInflationLimit.TooLargeException ? "The PDF is too large to process."
                    : "The PDF could not be opened: it may be damaged.");
        }

        /** A step that did not end yet still uses the file: it is closed after it. */
        void close() {
            last.whenComplete((result, error) -> {
                if (pdf != null) {
                    try {
                        pdf.close();
                    } catch (IOException e) {
                        log.debug("Could not close a PDF", e);
                    }
                }
            });
        }

        List<Page> open(boolean readsScanned, int maxPages, int maxCharacters) throws IOException {
            pdf = Loader.loadPDF(bytes, "", null, null, () -> new ScratchFile(MemoryUsageSetting.setupTempFileOnly(MAX_SCRATCH_BYTES)));
            if (pdf.getNumberOfPages() > maxPages) {
                throw new MediaException("The PDF has " + pdf.getNumberOfPages() + " pages; the limit is " + maxPages + ".");
            }
            BoundedStripper stripper = new BoundedStripper();
            List<Page> pages = new ArrayList<>();
            int scanned = 0;
            long total = 0;
            for (int i = 0; i < pdf.getNumberOfPages() && !abandoned; i++) {
                stripper.setStartPage(i + 1);
                stripper.setEndPage(i + 1);
                stripper.characters = 0;
                String text = stripper.getText(pdf);
                total += Math.max(stripper.characters, text.length());
                if (total > maxCharacters) {
                    throw new MediaException("The document has more than " + maxCharacters + " characters, the limit.");
                }
                if (maxCharacters != Integer.MAX_VALUE && stripper.characters > BoundedStripper.MAX) {
                    throw new MediaException("Page " + (i + 1) + " has too much text to process.");
                }
                boolean isScanned = isScanned(i, text);
                if (isScanned && readsScanned && ++scanned > MAX_SCANNED_PAGES) {
                    throw new MediaException("The PDF has more than " + MAX_SCANNED_PAGES + " scanned pages, the limit to read.");
                }
                pages.add(new Page(text, isScanned));
            }
            return pages;
        }

        /** Without any text, what is drawn decides: a page may have letters drawn as lines, or nothing at all. */
        private boolean isScanned(int index, String text) throws IOException {
            long visible = text.codePoints().filter(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c)).count();
            return visible < MIN_TEXT && largestImage(pdf.getPage(index)) > 0
                    || visible == 0 && pdf.getPage(index).hasContents() && !isBlank(render(index, BLANK_CHECK_SCALE));
        }

        byte[] draw(int index) throws IOException {
            PDPage page = pdf.getPage(index);
            if (largestImage(page) > MAX_IMAGE_PIXELS) {
                throw new MediaException("The image of page " + (index + 1) + " is too large to read.");
            }
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            ImageIO.write(render(index, MAX_SCALE), "jpeg", jpeg);
            return jpeg.toByteArray();
        }

        private BufferedImage render(int index, float maxScale) throws IOException {
            PDRectangle box = pdf.getPage(index).getCropBox();
            PDFRenderer renderer = new PDFRenderer(pdf);
            renderer.setSubsamplingAllowed(true);
            return renderer.renderImage(index, Math.min(maxScale, PAGE_PIXELS / Math.max(box.getWidth(), box.getHeight())));
        }
    }

    /** Drops the characters of a page that would be cut anyway: each one takes much more memory than in the file. */
    private static final class BoundedStripper extends PDFTextStripper {
        private static final int MAX = MAX_TEXT * 2;
        private int characters;

        @Override
        protected void processTextPosition(TextPosition text) {
            if (characters++ <= MAX) {
                super.processTextPosition(text);
            }
        }
    }

    private static boolean isBlank(BufferedImage image) {
        int first = image.getRGB(0, 0);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) != first) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Pixels of the largest image of the page, or 0. From the dictionaries, so no image is decoded. */
    private static long largestImage(PDPage page) {
        return page.getResources() == null ? 0 : largestImage(page.getResources().getCOSObject(), 0);
    }

    private static long largestImage(COSDictionary resources, int depth) {
        COSDictionary objects = resources == null ? null : resources.getCOSDictionary(COSName.XOBJECT);
        if (objects == null || depth > MAX_FORM_DEPTH) {
            return 0;
        }
        long largest = 0;
        for (COSName name : objects.keySet()) {
            COSStream object = objects.getCOSStream(name);
            if (object == null) {
                continue;
            }
            COSName type = object.getCOSName(COSName.SUBTYPE);
            largest = Math.max(largest, COSName.IMAGE.equals(type)
                    ? Math.max(1L, (long) object.getInt(COSName.WIDTH, 0) * object.getInt(COSName.HEIGHT, 0))
                    : largestImage(object.getCOSDictionary(COSName.RESOURCES), depth + 1));
        }
        return largest;
    }
}
