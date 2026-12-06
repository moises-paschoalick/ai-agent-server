package ai.agent.media;

import ai.agent.memory.MessageImage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Base64;
import java.util.Optional;

/**
 * Reads what an image of a message holds, whether stored in the media store (a reference) or inline
 * (messages written before the media store). A reference whose media is gone gives empty.
 */
@Slf4j
@Component
public class MediaResolver {

    /** For code paths without a media store (tests): only inline images resolve. */
    private static final MediaResolver INLINE_ONLY = new MediaResolver(null);

    private final MediaStore media;

    @Autowired
    public MediaResolver(MediaStore media) {
        this.media = media;
    }

    public static MediaResolver inlineOnly() {
        return INLINE_ONLY;
    }

    /** The image's bytes in base64. */
    public Optional<String> base64(MessageImage image) {
        if (!image.inMediaStore()) {
            return Optional.of(image.data());
        }
        Optional<MediaContent> content = media == null ? Optional.empty() : media.find(image.mediaId());
        if (content.isEmpty()) {
            log.warn("Media {} of a message was not found", image.mediaId());
        }
        return content.map(c -> Base64.getEncoder().encodeToString(c.bytes()));
    }

    /** "data:<mime>;base64,..." (/v1 messages). */
    public Optional<String> dataUrl(MessageImage image) {
        return base64(image).map(data -> "data:" + image.mimeType() + ";base64," + data);
    }

    /** What the sync history shows: "/media/{id}" for a stored image, the data URL of an inline one. */
    public static String historyUrl(MessageImage image) {
        return image.inMediaStore() ? url(image.mediaId()) : image.toDataUrl();
    }

    /** Path that serves a stored file; null without one. */
    public static String url(String mediaId) {
        return mediaId == null ? null : "/media/" + mediaId;
    }
}
