package ai.agent.tools.internal;

import ai.agent.media.MediaKind;
import dev.langchain4j.data.image.Image;
import dev.langchain4j.exception.InvalidRequestException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.image.ImageModel;
import dev.langchain4j.model.output.Response;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class GenerateImageToolTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};

    /** Records (size, prompt) of every call and answers with {@code answer}. */
    private final List<String> calls = new ArrayList<>();
    private Supplier<Image> answer = () -> Image.builder().base64Data(Base64.getEncoder().encodeToString(PNG)).build();

    private GenerateImageTool tool(int max) {
        return new GenerateImageTool("1024x1024", max, Duration.ofSeconds(5), size -> new ImageModel() {
            @Override
            public Response<Image> generate(String prompt) {
                calls.add(size + "|" + prompt);
                return Response.from(answer.get());
            }
        });
    }

    private InternalToolResult run(String args, int prior) {
        return tool(2).execute(new InternalToolCall("thread_1", args, prior));
    }

    @Test
    void generatesOneImageWithTheChosenSize() {
        InternalToolResult result = run("{\"prompt\":\"paisagem\",\"size\":\"1536x1024\"}", 0);

        assertThat(calls).containsExactly("1536x1024|paisagem");
        assertThat(result.text()).doesNotStartWith("Error").contains("1536x1024");
        assertThat(result.media()).singleElement().satisfies(m -> {
            assertThat(m.kind()).isEqualTo(MediaKind.IMAGE);
            assertThat(m.mimeType()).isEqualTo("image/png");
            assertThat(m.bytes()).isEqualTo(PNG);
        });
    }

    @Test
    void defaultSizeWhenNoneIsGiven() {
        run("{\"prompt\":\"um gato\"}", 0);

        assertThat(calls).containsExactly("1024x1024|um gato");
    }

    @Test
    void argumentsAreCheckedBeforeTheProvider() {
        assertThat(run("{}", 0).text()).isEqualTo("Error: prompt is required.");
        assertThat(run("{\"prompt\":\"   \"}", 0).text()).isEqualTo("Error: prompt is required.");
        assertThat(run("{\"prompt\":\"" + "a".repeat(4001) + "\"}", 0).text()).contains("4000");
        assertThat(run("{\"prompt\":\"x\",\"size\":\"800x600\"}", 0).text()).contains("1024x1024, 1536x1024, 1024x1536");
        assertThat(run("not json", 0).text()).startsWith("Error:");
        assertThat(calls).isEmpty();
    }

    @Test
    void limitPerMessage() {
        InternalToolResult third = run("{\"prompt\":\"x\"}", 2);

        assertThat(third.text()).startsWith("Error:").contains("limit of 2");
        assertThat(third.media()).isEmpty();
        assertThat(calls).isEmpty();
        assertThat(run("{\"prompt\":\"x\"}", 1).media()).hasSize(1);
    }

    @Test
    void answerWithoutDataIsAFailure() {
        answer = () -> Image.builder().revisedPrompt("nothing").build();

        assertThat(run("{\"prompt\":\"x\"}", 0).text()).isEqualTo("Error: the image provider returned no image data.");
    }

    @Test
    void providerErrorsBecomeGenericText(CapturedOutput output) {
        answer = () -> { throw new TimeoutException("slow"); };
        assertThat(run("{\"prompt\":\"segredo do cliente\"}", 0).text()).isEqualTo("Error: image generation timed out.");

        answer = () -> { throw new InvalidRequestException("Your request was rejected: segredo do cliente"); };
        assertThat(run("{\"prompt\":\"segredo do cliente\"}", 0).text())
                .isEqualTo("Error: the image provider refused the request (for example, content policy).");

        answer = () -> { throw new IllegalStateException("org org-123 billing"); };
        InternalToolResult other = run("{\"prompt\":\"segredo do cliente\"}", 0);
        assertThat(other.text()).isEqualTo("Error: image generation failed.");
        assertThat(other.media()).isEmpty();

        assertThat(output.getAll()).doesNotContain("segredo do cliente").doesNotContain("org-123");
    }
}
