package ai.agent.media;

import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.filter.DecodeOptions;
import org.apache.pdfbox.filter.DecodeResult;
import org.apache.pdfbox.filter.Filter;
import org.apache.pdfbox.filter.FilterFactory;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

/**
 * Stops PDFBox from decompressing one stream to more than a fixed size: it keeps the result in memory, and a file of
 * a few megabytes can hold gigabytes. PDFBox has no setting for it, hence the reflection; every stream, of any kind
 * and encrypted or not, goes through the filters replaced here.
 */
final class PdfInflationLimit extends Filter {

    /** Above an A4 page scanned in color at 600 dpi. */
    static final int MAX_BYTES = 128 * 1024 * 1024;

    /** Not an IOException: PDFBox would take the stream for a damaged one and skip it. */
    static final class TooLargeException extends RuntimeException {
        TooLargeException() {
            super("A stream of the PDF decompresses to more than " + MAX_BYTES + " bytes");
        }
    }

    private final Filter filter;

    private PdfInflationLimit(Filter filter) {
        this.filter = filter;
    }

    /** For the whole process; installing again changes nothing. */
    @SuppressWarnings("unchecked")
    static synchronized void install() {
        try {
            Field field = FilterFactory.class.getDeclaredField("filters");
            field.setAccessible(true);
            Map<COSName, Filter> filters = (Map<COSName, Filter>) field.get(FilterFactory.INSTANCE);
            for (List<COSName> names : List.of(List.of(COSName.FLATE_DECODE, COSName.FLATE_DECODE_ABBREVIATION),
                    List.of(COSName.LZW_DECODE, COSName.LZW_DECODE_ABBREVIATION),
                    List.of(COSName.RUN_LENGTH_DECODE, COSName.RUN_LENGTH_DECODE_ABBREVIATION))) {
                Filter current = filters.get(names.getFirst());
                if (!(current instanceof PdfInflationLimit)) {
                    Filter limited = new PdfInflationLimit(current);
                    names.forEach(name -> filters.put(name, limited));
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("This version of PDFBox does not allow limiting the size of decompressed data", e);
        }
    }

    @Override
    public DecodeResult decode(InputStream encoded, OutputStream decoded, COSDictionary parameters, int index) throws IOException {
        return filter.decode(encoded, new Limited(decoded), parameters, index);
    }

    @Override
    public DecodeResult decode(InputStream encoded, OutputStream decoded, COSDictionary parameters, int index, DecodeOptions options)
            throws IOException {
        return filter.decode(encoded, new Limited(decoded), parameters, index, options);
    }

    @Override
    protected void encode(InputStream input, OutputStream encoded, COSDictionary parameters) throws IOException {
        filter.encode(input, encoded, parameters, 0);
    }

    private static final class Limited extends FilterOutputStream {
        private long written;

        Limited(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            count(1);
            out.write(b);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            count(length);
            out.write(bytes, offset, length);
        }

        private void count(int bytes) {
            written += bytes;
            if (written > MAX_BYTES) {
                throw new TooLargeException();
            }
        }
    }
}
