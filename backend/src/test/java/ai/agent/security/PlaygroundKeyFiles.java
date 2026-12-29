package ai.agent.security;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** A playground key file with a known key, for tests that call as the playground: the key only comes from the file. */
public final class PlaygroundKeyFiles {

    private PlaygroundKeyFiles() {
    }

    /** Writes the key to a new file under build/ and returns its path, for agent.playground-key-file. */
    public static String write(String key) {
        Path file = Path.of("build/test-data/playground-keys/" + System.nanoTime() + "/playground.key");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, key);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return file.toString();
    }
}
