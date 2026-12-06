package ai.agent.tools.internal;

import ai.agent.media.MediaKind;
import ai.agent.tools.ToolDefinition;
import dev.langchain4j.data.image.Image;
import dev.langchain4j.exception.InvalidRequestException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.image.ImageModel;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * generate_image: one image per call from the configured image model, at most {@code maxPerMessage}
 * since the last user message. Arguments and limits are checked before the provider is called;
 * provider errors come back as generic text (the raw message may carry the prompt or account details).
 */
@Slf4j
public class GenerateImageTool implements InternalTool {

    public static final String NAME = "generate_image";
    public static final List<String> SIZES = List.of("1024x1024", "1536x1024", "1024x1536");
    static final int MAX_PROMPT = 4000;
    /** A downloaded image (providers that answer with a link) may be at most this big. */
    static final int MAX_DOWNLOAD = 20 * 1024 * 1024;

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ToolDefinition DEFINITION;

    static {
        Map<String, Object> prompt = new LinkedHashMap<>();
        prompt.put("type", "string");
        prompt.put("description", "What the image shows, in detail (subject, style, colors, composition). "
                + "Write it in English for best results.");
        Map<String, Object> size = new LinkedHashMap<>();
        size.put("type", "string");
        size.put("enum", SIZES);
        size.put("description", "1024x1024 (square), 1536x1024 (landscape) or 1024x1536 (portrait).");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("prompt", prompt);
        properties.put("size", size);
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("type", "object");
        parameters.put("properties", properties);
        parameters.put("required", List.of("prompt"));
        DEFINITION = new ToolDefinition(NAME, "Generates one image from a text description and shows it to the user "
                + "with your answer. Use it only when the user asks for an image, drawing, picture or illustration. "
                + "After it succeeds, answer briefly; do not describe or repeat the image data.", parameters, false);
    }

    private final String defaultSize;
    private final int maxPerMessage;
    private final Duration timeout;
    private final Function<String, ImageModel> modelForSize;
    private final Map<String, ImageModel> models = new ConcurrentHashMap<>();
    private final HttpClient http;

    /** {@code modelForSize} builds the image model for one size (the size is fixed per client). */
    public GenerateImageTool(String defaultSize, int maxPerMessage, Duration timeout, Function<String, ImageModel> modelForSize) {
        this.defaultSize = defaultSize;
        this.maxPerMessage = maxPerMessage;
        this.timeout = timeout;
        this.modelForSize = modelForSize;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    @Override
    public ToolDefinition definition() {
        return DEFINITION;
    }

    @Override
    public InternalToolResult execute(InternalToolCall call) {
        JsonNode args;
        try {
            args = call.argumentsJson() == null || call.argumentsJson().isBlank()
                    ? JSON.createObjectNode() : JSON.readTree(call.argumentsJson());
        } catch (RuntimeException e) {
            return InternalToolResult.failure("the arguments are not a valid JSON object.");
        }
        JsonNode promptNode = args.get("prompt");
        String prompt = promptNode != null && promptNode.isString() ? promptNode.stringValue().strip() : "";
        if (prompt.isEmpty()) {
            return InternalToolResult.failure("prompt is required.");
        }
        if (prompt.length() > MAX_PROMPT) {
            return InternalToolResult.failure("prompt must be at most " + MAX_PROMPT + " characters.");
        }
        JsonNode sizeNode = args.get("size");
        String size = sizeNode == null || sizeNode.isNull() || (sizeNode.isString() && sizeNode.stringValue().isBlank())
                ? defaultSize : sizeNode.asString();
        if (!SIZES.contains(size)) {
            return InternalToolResult.failure("size must be one of " + String.join(", ", SIZES) + ".");
        }
        if (call.priorImagesThisMessage() >= maxPerMessage) {
            return InternalToolResult.failure("the limit of " + maxPerMessage + " generated image"
                    + (maxPerMessage == 1 ? "" : "s") + " per message was reached; no image was generated.");
        }

        Image image;
        try {
            image = models.computeIfAbsent(size, modelForSize).generate(prompt).content();
        } catch (RuntimeException e) {
            log.warn("Image generation failed ({}), prompt of {} characters", e.getClass().getSimpleName(), prompt.length());
            return InternalToolResult.failure(reason(e));
        }
        byte[] bytes;
        try {
            bytes = bytesOf(image);
        } catch (IOException | RuntimeException e) {
            log.warn("Image download failed ({})", e.getClass().getSimpleName());
            return InternalToolResult.failure("the image provider returned no image data.");
        }
        if (bytes == null || bytes.length == 0) {
            return InternalToolResult.failure("the image provider returned no image data.");
        }
        String mime = image.mimeType() != null && image.mimeType().startsWith("image/") ? image.mimeType() : "image/png";
        return InternalToolResult.success("Image generated (" + size + ") and shown to the user with your answer.",
                List.of(new GeneratedMedia(MediaKind.IMAGE, mime, bytes)));
    }

    static String reason(RuntimeException e) {
        if (e instanceof TimeoutException || e.getCause() instanceof java.net.http.HttpTimeoutException) {
            return "image generation timed out.";
        }
        if (e instanceof InvalidRequestException) {
            return "the image provider refused the request (for example, content policy).";
        }
        return "image generation failed.";
    }

    /** Base64 data when the provider sends it, else the image downloaded from its link. */
    private byte[] bytesOf(Image image) throws IOException {
        if (image.base64Data() != null && !image.base64Data().isBlank()) {
            return Base64.getDecoder().decode(image.base64Data());
        }
        URI url = image.url();
        if (url == null || !"https".equals(url.getScheme())) {
            return null;
        }
        try {
            HttpResponse<InputStream> response = http.send(HttpRequest.newBuilder(url).timeout(timeout).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    return null;
                }
                byte[] bytes = body.readNBytes(MAX_DOWNLOAD + 1);
                return bytes.length > MAX_DOWNLOAD ? null : bytes;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }
}
