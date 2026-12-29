package ai.agent.knowledge;

import ai.agent.llm.provider.OpenAiTokens;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.TokenCountEstimator;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a text by paragraphs, lines, sentences and words into chunks of a number of tokens, repeating the end of each
 * one in the next. Each page of a PDF is split alone, so a chunk has one page. Counts OpenAI's tokens, near enough for
 * the other providers.
 */
final class Chunker {

    static final int DEFAULT_SIZE = 600;
    static final int DEFAULT_OVERLAP = 100;

    private static final TokenCountEstimator TOKENS = OpenAiTokens.EMBEDDING;

    record Piece(Integer page, String text, int tokens) {}

    private Chunker() {}

    static List<Piece> split(List<DocumentReader.Page> pages, int size, int overlap) {
        DocumentSplitter splitter = DocumentSplitters.recursive(size, overlap, TOKENS);
        List<Piece> pieces = new ArrayList<>();
        for (DocumentReader.Page page : pages) {
            for (TextSegment segment : splitter.split(Document.from(page.text()))) {
                pieces.add(new Piece(page.number(), segment.text(), TOKENS.estimateTokenCountInText(segment.text())));
            }
        }
        return pieces;
    }
}
