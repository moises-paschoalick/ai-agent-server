package ai.agent.support;

import dev.langchain4j.data.image.Image;
import dev.langchain4j.model.image.ImageModel;
import dev.langchain4j.model.output.Response;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Image model of tests: answers with a tiny PNG (or the queued failure) and records every prompt. */
@Component
public class StubImageModel implements ImageModel {

    public static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=");

    private final List<String> prompts = new ArrayList<>();
    private final AtomicReference<RuntimeException> failure = new AtomicReference<>();

    @Override
    public synchronized Response<Image> generate(String prompt) {
        prompts.add(prompt);
        RuntimeException next = failure.getAndSet(null);
        if (next != null) {
            throw next;
        }
        return Response.from(Image.builder().base64Data(Base64.getEncoder().encodeToString(PNG)).mimeType("image/png").build());
    }

    public synchronized void reset() {
        prompts.clear();
        failure.set(null);
    }

    public void failNext(RuntimeException e) {
        failure.set(e);
    }

    public synchronized List<String> prompts() {
        return List.copyOf(prompts);
    }
}
