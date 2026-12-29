package ai.agent.support;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.exception.InternalServerException;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Texts with words in common are close: each word is one of {@link #DIMENSIONS} dimensions. Fails while told to. */
public class StubEmbeddingModel implements EmbeddingModel {

    public static final int DIMENSIONS = 256;
    private static volatile boolean failing;

    public static void failing(boolean value) {
        failing = value;
    }

    @Override
    public Response<List<Embedding>> embedAll(List<TextSegment> segments) {
        if (failing) {
            throw new InternalServerException("stub embeddings are down: secret-of-the-provider");
        }
        return Response.from(segments.stream().map(s -> Embedding.from(vector(s.text()))).toList(), new TokenUsage(segments.size() * 10, 0));
    }

    private static float[] vector(String text) {
        float[] vector = new float[DIMENSIONS];
        vector[0] = 0.1f;
        for (String word : Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).split("[^\\p{L}\\p{M}\\p{N}]+")) {
            if (word.length() > 3) {
                vector[Math.floorMod(word.hashCode(), DIMENSIONS)] += 1;
            }
        }
        return vector;
    }
}
