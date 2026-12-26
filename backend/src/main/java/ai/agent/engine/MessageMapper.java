package ai.agent.engine;

import ai.agent.memory.MessageImage;
import ai.agent.memory.StoredMessage;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * StoredMessage -> LangChain4j messages, rebuilt on every model call.
 */
public final class MessageMapper {

    private MessageMapper() {
    }

    /** Only inline images resolve (tests and callers without a media store). */
    public static List<ChatMessage> toChatMessages(String instructions, List<StoredMessage> history) {
        return toChatMessages(instructions, history, image -> Optional.ofNullable(image.data()));
    }

    /**
     * {@code images} gives the base64 bytes of an image (from the media store or inline); an image it
     * cannot resolve is left out of the message.
     */
    public static List<ChatMessage> toChatMessages(String instructions, List<StoredMessage> history,
                                                   Function<MessageImage, Optional<String>> images) {
        List<ChatMessage> messages = new ArrayList<>();
        if (instructions != null && !instructions.isBlank()) {
            messages.add(SystemMessage.from(instructions));
        }
        // A stopped answer is only shown: the model must not go on from a text nobody wanted
        history.stream().filter(m -> !m.interrupted()).forEach(m -> messages.add(toChatMessage(m, images)));
        return messages;
    }

    static ChatMessage toChatMessage(StoredMessage message) {
        return toChatMessage(message, image -> Optional.ofNullable(image.data()));
    }

    static ChatMessage toChatMessage(StoredMessage message, Function<MessageImage, Optional<String>> images) {
        return switch (message.role()) {
            case USER -> toUserMessage(message, images);
            case ASSISTANT -> message.toolCalls().isEmpty()
                    ? AiMessage.from(message.content())
                    : AiMessage.from(blankToNull(message.content()), message.toolCalls().stream()
                            .map(c -> ToolExecutionRequest.builder().id(c.id()).name(c.name()).arguments(c.argumentsJson()).build())
                            .toList());
            case TOOL -> ToolExecutionResultMessage.from(message.toolCallId(), message.toolName(), message.content());
        };
    }

    /** Text (with that of the files) alone or, with images, the text (when not blank) followed by each image, in order. */
    private static UserMessage toUserMessage(StoredMessage message, Function<MessageImage, Optional<String>> images) {
        String text = message.fullText();
        if (message.images().isEmpty()) {
            return UserMessage.from(text);
        }
        List<Content> contents = new ArrayList<>();
        if (text != null && !text.isBlank()) {
            contents.add(TextContent.from(text));
        }
        message.images().forEach(image -> images.apply(image)
                .ifPresent(data -> contents.add(ImageContent.from(data, image.mimeType()))));
        if (contents.isEmpty()) {
            return UserMessage.from(text == null ? "" : text);
        }
        return UserMessage.from(contents);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }
}
