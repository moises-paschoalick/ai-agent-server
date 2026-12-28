package ai.agent.channels.whatsapp;

import ai.agent.channels.ChannelMessage.Media;
import ai.agent.media.MediaKind;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/** What a notification of the webhook brought, by number of the business. */
public record WhatsAppNotification(String phoneNumberId, List<Message> messages, List<Undelivered> undelivered) {

    /**
     * {@code id} is Meta's message id (wamid). {@code contactId} is the number of the person or, when they hide it, their
     * business-scoped id. {@code text} is the caption (possibly empty) when there is {@code media}.
     */
    public record Message(String id, String contactId, String contactName, String text, Media media) {}

    /** A message of ours that Meta accepted and did not deliver. {@code tag} is the one it was sent with, "" without one. */
    public record Undelivered(String tag, String error) {}

    public static List<WhatsAppNotification> parse(JsonNode body) {
        List<WhatsAppNotification> notifications = new ArrayList<>();
        for (JsonNode entry : body.path("entry")) {
            for (JsonNode change : entry.path("changes")) {
                if (!change.path("field").asString("").equals("messages")) {
                    continue;
                }
                JsonNode value = change.path("value");
                List<Message> messages = new ArrayList<>();
                for (JsonNode each : value.path("messages")) {
                    Message message = message(each, value.path("contacts"));
                    if (message != null) {
                        messages.add(message);
                    }
                }
                List<Undelivered> undelivered = new ArrayList<>();
                for (JsonNode status : value.path("statuses")) {
                    if (status.path("status").asString("").equals("failed")) {
                        undelivered.add(new Undelivered(status.path("biz_opaque_callback_data").asString(""),
                                WhatsAppClient.describe(status.path("errors").path(0), "Meta did not deliver the message.")));
                    }
                }
                notifications.add(new WhatsAppNotification(value.path("metadata").path("phone_number_id").asString(""), messages, undelivered));
            }
        }
        return notifications;
    }

    /** Null when it is not a text, audio, image or PDF sent by a person outside a group, the only kinds a channel answers. */
    private static Message message(JsonNode message, JsonNode contacts) {
        String id = message.path("id").asString("");
        String userId = message.path("from_user_id").asString("");
        String contactId = message.path("from").asString("").isBlank() ? userId : message.path("from").asString("");
        if (id.isBlank() || contactId.isBlank() || message.hasNonNull("group_id")) {
            return null;
        }
        String type = message.path("type").asString("");
        JsonNode content = message.path(type);
        String text = content.path(type.equals("text") ? "body" : "caption").asString("");
        Media media = switch (type) {
            case "audio" -> media(MediaKind.AUDIO, content, "audio/ogg");
            case "image" -> media(MediaKind.IMAGE, content, "image/jpeg");
            case "document" -> mimeType(content, "").equals("application/pdf") ? media(MediaKind.DOCUMENT, content, "") : null;
            default -> null;
        };
        if (media == null && (!type.equals("text") || text.isBlank())) {
            return null;
        }
        return new Message(id, contactId, name(contacts, contactId, userId), media == null ? text : text.strip(), media);
    }

    private static Media media(MediaKind kind, JsonNode content, String defaultType) {
        String id = content.path("id").asString("");
        return id.isBlank() ? null : new Media(kind, id, mimeType(content, defaultType), null, null,
                content.hasNonNull("filename") ? content.path("filename").asString("") : null);
    }

    /** Without the parameters: voice notes are "audio/ogg; codecs=opus". */
    private static String mimeType(JsonNode content, String defaultType) {
        return content.path("mime_type").asString(defaultType).split(";")[0].strip();
    }

    private static String name(JsonNode contacts, String contactId, String userId) {
        for (JsonNode contact : contacts) {
            if (contact.path("wa_id").asString("").equals(contactId)
                    || (!userId.isBlank() && contact.path("user_id").asString("").equals(userId))) {
                JsonNode profile = contact.path("profile");
                String name = profile.path("name").asString("").strip();
                return name.isEmpty() ? profile.path("username").asString("").strip() : name;
            }
        }
        return "";
    }
}
