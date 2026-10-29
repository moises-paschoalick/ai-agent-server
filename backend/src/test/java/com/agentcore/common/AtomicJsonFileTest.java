package com.agentcore.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.core.type.TypeReference;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AtomicJsonFileTest {

    private static final TypeReference<List<String>> LIST = new TypeReference<>() {};
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(1_790_000_000L), ZoneOffset.UTC);

    @TempDir
    Path dir;

    @Test
    void writesAndReadsBackWithoutLeavingTheTempFile() {
        AtomicJsonFile file = new AtomicJsonFile(dir.resolve("x.json"), CLOCK);
        assertThat(file.read(LIST)).isEmpty();

        file.write(List.of("a", "b"));

        assertThat(new AtomicJsonFile(dir.resolve("x.json"), CLOCK).read(LIST)).contains(List.of("a", "b"));
        assertThat(dir.resolve("x.json.tmp")).doesNotExist();
    }

    @Test
    void unreadableFileIsKeptAsBackupOnTheNextWrite() throws Exception {
        Files.writeString(dir.resolve("x.json"), "{not json");
        AtomicJsonFile file = new AtomicJsonFile(dir.resolve("x.json"), CLOCK);

        assertThat(file.read(LIST)).isEmpty();
        file.write(List.of("new"));

        assertThat(Files.readString(dir.resolve("x.json.invalid-1790000000"))).isEqualTo("{not json");
        assertThat(file.read(LIST)).contains(List.of("new"));
    }
}
