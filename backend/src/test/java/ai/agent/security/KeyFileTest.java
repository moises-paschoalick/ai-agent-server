package ai.agent.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;

class KeyFileTest {

    @TempDir
    Path dir;

    private static boolean valid(String value) {
        return value.startsWith("key-");
    }

    @Test
    void createsTheFileOnceAndReusesIt() throws Exception {
        Path file = dir.resolve("nested/playground.key");
        AtomicInteger generated = new AtomicInteger();

        String first = KeyFile.readOrCreate(file, () -> "key-" + generated.incrementAndGet(), KeyFileTest::valid);
        String second = KeyFile.readOrCreate(file, () -> "key-" + generated.incrementAndGet(), KeyFileTest::valid);

        assertThat(first).isEqualTo("key-1").isEqualTo(second);
        assertThat(generated).hasValue(1);
        assertThat(Files.readString(file)).isEqualTo("key-1");
        try (var files = Files.list(file.getParent())) {
            assertThat(files).containsExactly(file);
        }
    }

    @Test
    void readsNothingWhenTheFileDoesNotExist() {
        assertThat(KeyFile.read(dir.resolve("none.key"), KeyFileTest::valid)).isNull();
    }

    @Test
    void onlyTheOwnerCanReadTheFile() throws Exception {
        assumeThat(dir.getFileSystem().supportedFileAttributeViews()).contains("posix");
        Path file = dir.resolve("secrets.key");

        KeyFile.readOrCreate(file, () -> "key-x", KeyFileTest::valid);

        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file))).isEqualTo("rw-------");
    }

    @Test
    void anEmptyOrInvalidFileStopsWithoutShowingNorReplacingIt() throws Exception {
        Path empty = dir.resolve("empty.key");
        Files.writeString(empty, "  \n");
        Path invalid = dir.resolve("invalid.key");
        Files.writeString(invalid, "truncated-secret");

        assertThatThrownBy(() -> KeyFile.readOrCreate(empty, () -> "key-new", KeyFileTest::valid))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining(empty.toString());
        assertThatThrownBy(() -> KeyFile.read(invalid, KeyFileTest::valid))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining(invalid.toString())
                .hasMessageNotContaining("truncated-secret");
        assertThat(Files.readString(empty)).isEqualTo("  \n");
        assertThat(Files.readString(invalid)).isEqualTo("truncated-secret");
    }

    @Test
    void aFolderThatIsAFileIsReported() throws Exception {
        Path notADirectory = Files.writeString(dir.resolve("file"), "x");

        assertThatThrownBy(() -> KeyFile.readOrCreate(notADirectory.resolve("playground.key"), () -> "key-x", KeyFileTest::valid))
                .isInstanceOf(UncheckedIOException.class).hasMessageContaining("playground.key");
    }

    @Test
    void aFolderWithoutWritePermissionIsReported() throws Exception {
        assumeThat(dir.getFileSystem().supportedFileAttributeViews()).contains("posix");
        Path locked = Files.createDirectory(dir.resolve("locked"));
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("r-x------"));
        assumeThat(Files.isWritable(locked)).as("running as root ignores permissions").isFalse();
        try {
            assertThatThrownBy(() -> KeyFile.readOrCreate(locked.resolve("playground.key"), () -> "key-x", KeyFileTest::valid))
                    .isInstanceOf(UncheckedIOException.class).hasMessageContaining("playground.key");
        } finally {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"));
        }
    }
}
