package ai.agent.memory;

/**
 * An image of a user message: {@code mimeType} (image/png, image/jpeg, image/webp or image/gif) and
 * exactly one of
 * <ul>
 *   <li>{@code data}: the base64 bytes, without the "data:" prefix: an image just received (validated by
 *   {@link ImageInputs}) or one stored inline before the media store existed;</li>
 *   <li>{@code mediaId}: the "med_" id of the image in the media store, for every message stored since.</li>
 * </ul>
 */
public record MessageImage(String mimeType, String data, String mediaId) {

    public MessageImage {
        if ((data == null) == (mediaId == null)) {
            throw new IllegalArgumentException("An image has either data or a media id");
        }
    }

    /** An inline image (base64 data). */
    public MessageImage(String mimeType, String data) {
        this(mimeType, data, null);
    }

    public static MessageImage inline(String mimeType, String data) {
        return new MessageImage(mimeType, data, null);
    }

    public static MessageImage stored(String mimeType, String mediaId) {
        return new MessageImage(mimeType, null, mediaId);
    }

    /** True for a media-store reference (not named isStored, so it is not written as a JSON field). */
    public boolean inMediaStore() {
        return mediaId != null;
    }

    /** "data:<mime>;base64,<data>" of an inline image. */
    public String toDataUrl() {
        if (inMediaStore()) {
            throw new IllegalStateException("A stored image has no inline data; read it from the media store");
        }
        return "data:" + mimeType + ";base64," + data;
    }
}
