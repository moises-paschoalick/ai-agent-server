package ai.agent.security;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A key the server generated and keeps in a file: the playground key or the secrets key. The file is written
 * once, readable only by the server's user where the file system has POSIX permissions, and never replaced:
 * if another process created it first, its value wins. An empty or invalid file stops the caller instead of
 * being overwritten, since it may hold the key that encrypted stored data. The content is never put in a message.
 */
final class KeyFile {

    private KeyFile() {
    }

    /** The key in the file, or null when the file does not exist. Throws when the content is not a valid key. */
    static String read(Path file, Predicate<String> valid) {
        if (!Files.exists(file)) {
            return null;
        }
        String value;
        try {
            value = Files.readString(file, StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new IllegalStateException("Could not read the key file " + file + ".", e);
        }
        if (value.isEmpty() || !valid.test(value)) {
            throw new IllegalStateException("The key file " + file + " is empty or invalid. Restore it, or delete it "
                    + "only if nothing was encrypted with it.");
        }
        return value;
    }

    /**
     * The key in the file, creating the file with a generated key when it does not exist.
     *
     * @throws UncheckedIOException when the file cannot be written
     */
    static String readOrCreate(Path file, Supplier<String> generator, Predicate<String> valid) {
        String existing = read(file, valid);
        if (existing != null) {
            return existing;
        }
        String value = generator.get();
        Path tmp = null;
        try {
            Path dir = file.toAbsolutePath().getParent();
            Files.createDirectories(dir);
            tmp = Files.createTempFile(dir, "." + file.getFileName(), ".tmp", ownerOnly(dir));
            Files.writeString(tmp, value, StandardCharsets.UTF_8);
            if (!publish(tmp, file)) {
                return read(file, valid);
            }
            if (!Files.exists(tmp)) {
                tmp = null;
            }
            return value;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write the key file " + file + ".", e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // a leftover temporary file holds no key that is in use
                }
            }
        }
    }

    /** Gives the temporary file its final name; false when another process created that name first. */
    private static boolean publish(Path tmp, Path file) throws IOException {
        try {
            // A hard link fails when the name exists, so a file created meanwhile is never replaced
            Files.createLink(file, tmp);
            return true;
        } catch (FileAlreadyExistsException e) {
            return false;
        } catch (UnsupportedOperationException | IOException e) {
            // No hard links on this file system: a move without REPLACE_EXISTING also refuses an existing name
            try {
                Files.move(tmp, file);
                return true;
            } catch (FileAlreadyExistsException exists) {
                return false;
            }
        }
    }

    private static FileAttribute<?>[] ownerOnly(Path dir) {
        if (dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            return new FileAttribute<?>[]{PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))};
        }
        return new FileAttribute<?>[0];
    }
}
