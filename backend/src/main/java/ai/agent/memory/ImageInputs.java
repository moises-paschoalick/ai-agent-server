package ai.agent.memory;

import ai.agent.errors.ValidationException;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Images of a user message as clients send them: base64 data URLs of PNG, JPEG, WebP or GIF, at most
 * {@value #MAX_IMAGES} per message and {@value #MAX_BYTES} bytes each once decoded. Shared by
 * POST /chat and every /v1 message input, so both answer the same 400s.
 */
public final class ImageInputs {

    public static final int MAX_IMAGES = 4;
    public static final int MAX_BYTES = 5 * 1024 * 1024;

    private static final Pattern DATA_URL =
            Pattern.compile("^data:([^;,]+);base64,(.*)$", Pattern.DOTALL);
    private static final List<String> TYPES = List.of("image/png", "image/jpeg", "image/webp", "image/gif");

    private ImageInputs() {
    }

    /** The validated images, in order; null or empty gives an empty list. */
    public static List<MessageImage> parse(List<String> dataUrls, String param) {
        if (dataUrls == null || dataUrls.isEmpty()) {
            return List.of();
        }
        if (dataUrls.size() > MAX_IMAGES) {
            throw new ValidationException("A message accepts at most " + MAX_IMAGES + " images.", param);
        }
        List<MessageImage> images = new ArrayList<>();
        for (String url : dataUrls) {
            images.add(parseOne(url, param));
        }
        return List.copyOf(images);
    }

    /** One data URL. */
    public static MessageImage parseOne(String url, String param) {
        if (url == null || url.isBlank()) {
            throw new ValidationException("An image must be a data URL (data:image/...;base64,...).", param);
        }
        Matcher m = DATA_URL.matcher(url.strip());
        if (!m.matches()) {
            throw new ValidationException("Only data URLs (data:image/...;base64,...) are supported for images.", param);
        }
        String mimeType = m.group(1).toLowerCase();
        if (!TYPES.contains(mimeType)) {
            throw new ValidationException("Image type '" + mimeType + "' is not supported; use one of "
                    + String.join(", ", TYPES) + ".", param);
        }
        String data = m.group(2).replaceAll("\\s", "");
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(data);
        } catch (IllegalArgumentException e) {
            throw new ValidationException("Image data is not valid base64.", param);
        }
        if (bytes.length == 0) {
            throw new ValidationException("Image data is empty.", param);
        }
        if (bytes.length > MAX_BYTES) {
            throw new ValidationException("Each image must be at most 5 MB.", param);
        }
        return MessageImage.inline(mimeType, data);
    }
}
