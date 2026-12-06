package ai.agent.memory;

import ai.agent.errors.ValidationException;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageInputsTest {

    static String dataUrl(String mime, int bytes) {
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(new byte[bytes]);
    }

    @Test
    void acceptsTheFourTypesInOrder() {
        List<MessageImage> images = ImageInputs.parse(List.of(
                dataUrl("image/png", 10), dataUrl("image/jpeg", 10), dataUrl("image/webp", 10), dataUrl("IMAGE/GIF", 10)), "images");

        assertThat(images).extracting(MessageImage::mimeType)
                .containsExactly("image/png", "image/jpeg", "image/webp", "image/gif");
        assertThat(images.getFirst().toDataUrl()).isEqualTo(dataUrl("image/png", 10));
    }

    @Test
    void nullOrEmptyIsNoImages() {
        assertThat(ImageInputs.parse(null, "images")).isEmpty();
        assertThat(ImageInputs.parse(List.of(), "images")).isEmpty();
    }

    @Test
    void unsupportedType() {
        assertThatThrownBy(() -> ImageInputs.parse(List.of(dataUrl("image/bmp", 10)), "images"))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Image type 'image/bmp' is not supported; use one of image/png, image/jpeg, image/webp, image/gif.");
    }

    @Test
    void tooBig() {
        assertThat(ImageInputs.parse(List.of(dataUrl("image/png", ImageInputs.MAX_BYTES)), "images")).hasSize(1);
        assertThatThrownBy(() -> ImageInputs.parse(List.of(dataUrl("image/png", 6 * 1024 * 1024)), "images"))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Each image must be at most 5 MB.");
    }

    @Test
    void tooMany() {
        assertThatThrownBy(() -> ImageInputs.parse(Collections.nCopies(5, dataUrl("image/png", 1)), "images"))
                .isInstanceOf(ValidationException.class)
                .hasMessage("A message accepts at most 4 images.");
    }

    @Test
    void invalidBase64() {
        assertThatThrownBy(() -> ImageInputs.parse(List.of("data:image/png;base64,não é base64!"), "images"))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Image data is not valid base64.");
    }

    @Test
    void externalUrl() {
        assertThatThrownBy(() -> ImageInputs.parse(List.of("https://exemplo.com/foto.png"), "images"))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Only data URLs (data:image/...;base64,...) are supported for images.");
    }

    @Test
    void emptyOrBlank() {
        assertThatThrownBy(() -> ImageInputs.parse(List.of("data:image/png;base64,"), "images"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> ImageInputs.parse(List.of(" "), "images"))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void errorPointsAtTheGivenParam() {
        assertThatThrownBy(() -> ImageInputs.parse(List.of("x"), "content"))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getParam()).isEqualTo("content"));
    }
}
