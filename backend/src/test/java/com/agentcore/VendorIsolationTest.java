package com.agentcore;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-6 / CA-10: vendor classes of LangChain4j may only be imported in the llm.provider package.
 */
class VendorIsolationTest {

    private static final Path MAIN = Path.of("src/main/java");
    private static final Path ALLOWED = MAIN.resolve("com/agentcore/llm/provider");
    private static final Pattern VENDOR_IMPORT =
            Pattern.compile("^import\\s+(static\\s+)?dev\\.langchain4j\\.model\\.(openai|anthropic|googleai)\\.", Pattern.MULTILINE);

    static List<Path> violations(Path root, Path allowed) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.startsWith(allowed))
                    .filter(p -> {
                        try {
                            return VENDOR_IMPORT.matcher(Files.readString(p)).find();
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .toList();
        }
    }

    @Test
    void vendorClassesOnlyInProviderPackage() throws IOException {
        assertThat(violations(MAIN, ALLOWED)).isEmpty();
    }

    @Test
    void detectsAVendorImportOutsideTheProviderPackage(@org.junit.jupiter.api.io.TempDir Path tmp) throws IOException {
        Path file = tmp.resolve("com/agentcore/controller/Leak.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "package x;\nimport dev.langchain4j.model.openai.OpenAiChatModel;\nclass Leak {}\n");

        assertThat(violations(tmp, tmp.resolve("com/agentcore/llm/provider"))).containsExactly(file);
    }
}
