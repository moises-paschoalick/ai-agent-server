package ai.agent.media;

import ai.agent.errors.NotFoundException;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * GET /media/{id}: the bytes of a media file. Read-only: media is created through messages. The
 * content of an id never changes, so it is cached for a year; private, since the route needs the key.
 */
@RestController
public class MediaController {

    private final MediaStore media;

    public MediaController(MediaStore media) {
        this.media = media;
    }

    @GetMapping("/media/{id}")
    public ResponseEntity<byte[]> get(@PathVariable String id) {
        MediaContent content = media.find(id)
                .orElseThrow(() -> new NotFoundException("No media found with id '" + id + "'."));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.item().mimeType()))
                .contentLength(content.bytes().length)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().build().toString())
                .body(content.bytes());
    }
}
