package ai.agent.engine;

import ai.agent.memory.MessageImage;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MessageMapperTest {

    private static final ToolCall CALL = new ToolCall("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}");

    private final List<StoredMessage> history = List.of(
            StoredMessage.user("t", "status?"),
            StoredMessage.assistantToolCalls("t", "", List.of(CALL), "turn", null, null),
            StoredMessage.toolResult("t", CALL, "shipped", "turn", null),
            StoredMessage.assistantText("t", "Foi enviado.", null, null));

    @Test
    void mapsEveryKindInOrder() {
        List<ChatMessage> messages = MessageMapper.toChatMessages("Seja breve.", history);

        assertThat(messages).hasSize(5);
        assertThat(((SystemMessage) messages.get(0)).text()).isEqualTo("Seja breve.");
        assertThat(((UserMessage) messages.get(1)).singleText()).isEqualTo("status?");

        AiMessage toolTurn = (AiMessage) messages.get(2);
        assertThat(toolTurn.toolExecutionRequests()).singleElement().satisfies(r -> {
            assertThat(r.id()).isEqualTo("call_1");
            assertThat(r.name()).isEqualTo("get_order_status");
            assertThat(r.arguments()).isEqualTo("{\"order_id\":\"A-1001\"}");
        });

        ToolExecutionResultMessage result = (ToolExecutionResultMessage) messages.get(3);
        assertThat(result.id()).isEqualTo("call_1");
        assertThat(result.toolName()).isEqualTo("get_order_status");
        assertThat(result.text()).isEqualTo("shipped");

        assertThat(((AiMessage) messages.get(4)).text()).isEqualTo("Foi enviado.");
    }

    @Test
    void noSystemMessageWithoutInstructions() {
        assertThat(MessageMapper.toChatMessages(null, history).getFirst()).isInstanceOf(UserMessage.class);
        assertThat(MessageMapper.toChatMessages("  ", history).getFirst()).isInstanceOf(UserMessage.class);
    }

    private static final MessageImage PNG = new MessageImage("image/png", "iVBORw0KGgo=");
    private static final MessageImage JPEG = new MessageImage("image/jpeg", "/9j/4AAQ");

    @Test
    void userMessageWithTextAndImagesKeepsTheirOrder() {
        UserMessage user = (UserMessage) MessageMapper.toChatMessages(null,
                List.of(StoredMessage.user("t", "o que é isto?", List.of(PNG, JPEG)))).getFirst();

        assertThat(user.contents()).hasSize(3);
        assertThat(((TextContent) user.contents().get(0)).text()).isEqualTo("o que é isto?");
        ImageContent first = (ImageContent) user.contents().get(1);
        assertThat(first.image().base64Data()).isEqualTo("iVBORw0KGgo=");
        assertThat(first.image().mimeType()).isEqualTo("image/png");
        assertThat(((ImageContent) user.contents().get(2)).image().mimeType()).isEqualTo("image/jpeg");
    }

    @Test
    void userMessageWithOnlyAnImageHasNoTextPart() {
        UserMessage user = (UserMessage) MessageMapper.toChatMessages(null,
                List.of(StoredMessage.user("t", "", List.of(PNG)))).getFirst();

        assertThat(user.contents()).singleElement().isInstanceOf(ImageContent.class);
    }

    @Test
    void userMessageWithoutImagesIsUnchanged() {
        UserMessage user = (UserMessage) MessageMapper.toChatMessages(null, List.of(StoredMessage.user("t", "oi"))).getFirst();

        assertThat(user).isEqualTo(UserMessage.from("oi"));
    }

    @Test
    void storedAndInlineImagesBecomeTheSameImageContent() {
        MessageImage stored = MessageImage.stored("image/png", "med_1");
        java.util.function.Function<MessageImage, java.util.Optional<String>> resolve =
                i -> i.inMediaStore() ? java.util.Optional.of("iVBORw0KGgo=") : java.util.Optional.of(i.data());

        UserMessage fromStore = (UserMessage) MessageMapper.toChatMessages(null,
                List.of(StoredMessage.user("t", "x", List.of(stored))), resolve).getFirst();
        UserMessage inline = (UserMessage) MessageMapper.toChatMessages(null,
                List.of(StoredMessage.user("t", "x", List.of(PNG))), resolve).getFirst();

        assertThat(fromStore).isEqualTo(inline);
    }

    @Test
    void imageThatCannotBeResolvedIsLeftOut() {
        UserMessage user = (UserMessage) MessageMapper.toChatMessages(null,
                List.of(StoredMessage.user("t", "e isto?", List.of(MessageImage.stored("image/png", "med_gone"), JPEG))),
                i -> java.util.Optional.ofNullable(i.data())).getFirst();

        assertThat(user.contents()).hasSize(2);
        assertThat(((ImageContent) user.contents().get(1)).image().mimeType()).isEqualTo("image/jpeg");
    }
}
