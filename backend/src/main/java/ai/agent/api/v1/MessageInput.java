package ai.agent.api.v1;

import ai.agent.common.MetadataRules;
import ai.agent.errors.ValidationException;
import ai.agent.memory.ImageInputs;
import ai.agent.memory.MessageImage;
import ai.agent.memory.StoredMessage;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A /v1 message to create: role user|assistant, content (a string, or text parts joined by a line
 * break plus, for user messages, image_url parts with base64 data URLs), optional metadata.
 * Attachments and image files are not supported.
 */
record MessageInput(String role, String text, List<MessageImage> images, Map<String, String> metadata) {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, String>> STRINGS = new TypeReference<>() {};

    /** Content read from the request: joined text (may be empty) and the image data URLs. */
    private record Content(String text, List<String> imageUrls) {}

    static MessageInput parse(JsonNode json) {
        if (json == null || !json.isObject()) {
            throw new ValidationException("A message object is required", "content");
        }
        JsonNode role = json.get("role");
        if (role == null || !role.isString() || !(role.stringValue().equals("user") || role.stringValue().equals("assistant"))) {
            throw new ValidationException("role must be 'user' or 'assistant'", "role");
        }
        JsonNode attachments = json.get("attachments");
        if (attachments != null && attachments.isArray() && !attachments.isEmpty()) {
            throw new ValidationException("Attachments are not supported.", "attachments");
        }
        JsonNode metadata = json.get("metadata");
        Map<String, String> meta = metadata == null || metadata.isNull()
                ? Map.of()
                : MetadataRules.validated(MAPPER.convertValue(metadata, STRINGS));
        Content content = content(json.get("content"));
        if (!content.imageUrls().isEmpty() && !role.stringValue().equals("user")) {
            throw new ValidationException("Only user messages can have images.", "content");
        }
        List<MessageImage> images = ImageInputs.parse(content.imageUrls(), "content");
        if (content.text().isEmpty() && images.isEmpty()) {
            throw new ValidationException("content is required", "content");
        }
        return new MessageInput(role.stringValue(), content.text(), images, meta);
    }

    StoredMessage toStored(String threadId) {
        StoredMessage message = role.equals("user")
                ? StoredMessage.user(threadId, text, images)
                : StoredMessage.assistantText(threadId, text, null, null);
        return message.withMetadata(metadata);
    }

    private static Content content(JsonNode content) {
        if (content != null && content.isString()) {
            return new Content(content.stringValue(), List.of());
        }
        if (content == null || !content.isArray()) {
            return new Content("", List.of());
        }
        List<String> parts = new ArrayList<>();
        List<String> imageUrls = new ArrayList<>();
        for (JsonNode part : content) {
            String type = part.has("type") ? part.get("type").asString() : null;
            if ("image_url".equals(type)) {
                imageUrls.add(imageUrl(part));
                continue;
            }
            if (!"text".equals(type)) {
                throw new ValidationException("Content type '" + type + "' is not supported.", "content");
            }
            JsonNode value = part.get("text");
            if (value != null && value.isObject()) {
                value = value.get("value");
            }
            if (value == null || !value.isString()) {
                throw new ValidationException("Text parts need a 'text' string", "content");
            }
            parts.add(value.stringValue());
        }
        return new Content(String.join("\n", parts), imageUrls);
    }

    /** {"type":"image_url","image_url":{"url":"data:...","detail"?}}; detail is accepted and ignored. */
    private static String imageUrl(JsonNode part) {
        JsonNode image = part.get("image_url");
        JsonNode url = image != null && image.isObject() ? image.get("url") : image;
        if (url == null || !url.isString()) {
            throw new ValidationException("Image parts need an 'image_url.url' string", "content");
        }
        return url.stringValue();
    }
}
