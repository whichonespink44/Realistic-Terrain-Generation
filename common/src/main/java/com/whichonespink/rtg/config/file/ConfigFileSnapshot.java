package com.whichonespink.rtg.config.file;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;

/**
 * Captures a config file's original bytes for guarded replacement and recovery.
 *
 * <p>Reads are size-limited and reject malformed UTF-8. Saving checks that the file still matches the snapshot,
 * flushes a temporary file and requires an atomic move. Existing files get a recovery copy under the config
 * directory's tmp folder, with the five newest copies retained per file after a successful save.
 *
 * <p>Callers must validate the replacement text first. A snapshot doesn't advance after saving, and these
 * checks aren't a lock against other editors or an atomic transaction across several files.
 */
public final class ConfigFileSnapshot {

    private static final System.Logger LOGGER = System.getLogger(ConfigFileSnapshot.class.getName());
    private static final int RECOVERY_LIMIT = 5;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private final Path path;
    private final byte[] original;

    private ConfigFileSnapshot(Path path, byte[] original) {

        this.path = path;
        this.original = original;
    }

    public static ConfigFileSnapshot expecting(Path path, String text) throws IOException {

        ByteBuffer encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(text));
        byte[] bytes = new byte[encoded.remaining()];
        encoded.get(bytes);
        return new ConfigFileSnapshot(path.toAbsolutePath().normalize(), bytes);
    }

    public static ConfigFileSnapshot read(Path path) throws IOException {

        Path absolute = path.toAbsolutePath().normalize();
        if (!Files.exists(absolute, LinkOption.NOFOLLOW_LINKS)) {
            return new ConfigFileSnapshot(absolute, null);
        }

        return new ConfigFileSnapshot(absolute, readBytes(absolute));
    }

    private static byte[] readBytes(Path path) throws IOException {

        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Config is not a regular file: " + path);
        }

        try (var input = Files.newInputStream(path)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw new IOException("Config exceeds " + MAX_BYTES + " bytes: " + path);
            }

            return bytes;
        }
    }

    public boolean exists() {

        return original != null;
    }

    public String text() throws IOException {

        if (original == null) {
            return "";
        }

        // Reject malformed UTF-8 rather than replacing bytes during a later update.
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(original)).toString();
    }

    public Path path() {

        return path;
    }

    public void removeValidated() throws IOException {

        verifyUnchanged();
        Files.deleteIfExists(path);
    }

    public boolean saveValidated(String text) throws IOException {

        Objects.requireNonNull(text, "text");
        ByteBuffer encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(text));
        byte[] replacement = new byte[encoded.remaining()];
        encoded.get(replacement);
        if (replacement.length > MAX_BYTES) {
            throw new IOException("Updated config exceeds " + MAX_BYTES + " bytes: " + path);
        }

        verifyUnchanged();
        if (Arrays.equals(original, replacement)) {
            return false;
        }

        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(temporaryDirectory(), path.getFileName() + ".", ".pending");
        boolean replaced = false;
        IOException failure = null;
        try {
            writeAndFlush(temporary, replacement);
            Path backup = null;
            if (original != null) {
                backup = writeBackup();
            }

            replaceValidated(temporary);
            replaced = true;
            pruneRecoveryCopies(backup);
            return true;
        }
        catch (IOException exception) {
            failure = exception;
            throw exception;
        }
        finally {
            if (!replaced) {
                try {
                    Files.deleteIfExists(temporary);
                }
                catch (IOException cleanupFailure) {
                    if (failure != null) {
                        failure.addSuppressed(cleanupFailure);
                    }
                    else {
                        throw cleanupFailure;
                    }
                }
            }
        }
    }

    private void replaceValidated(Path temporary) throws IOException {

        for (int attempt = 0; ; attempt++) {

            // Recheck external edits after each wait as well as before the first replacement.
            verifyUnchanged();
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            }
            catch (AccessDeniedException exception) {

                // Windows can briefly deny replacement while another process holds the file.
                if (attempt >= 4) {
                    throw exception;
                }

                try {
                    Thread.sleep(25);
                }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while replacing config: " + path, interrupted);
                }
            }
        }
    }

    private void verifyUnchanged() throws IOException {

        if (original == null) {
            if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Config was created after loading; refusing to overwrite: " + path);
            }

            return;
        }

        if (!Arrays.equals(original, readBytes(path))) {
            throw new IOException("Config changed after loading; refusing to overwrite: " + path);
        }
    }

    private Path temporaryDirectory() throws IOException {

        Path directory = path.getParent().resolve("tmp");
        Files.createDirectories(directory);
        return directory;
    }

    private Path writeBackup() throws IOException {

        Path backup = Files.createTempFile(temporaryDirectory(), path.getFileName() + ".backup-", ".bak");

        // Preserve the previous revision before replacing the active config.
        writeAndFlush(backup, original);
        return backup;
    }

    private void pruneRecoveryCopies(Path newest) {

        String prefix = path.getFileName() + ".backup-";
        var copies = new ArrayList<RecoveryCopy>();
        try {
            try (var files = Files.list(path.getParent().resolve("tmp"))) {
                for (Path file : files.toList()) {
                    String name = file.getFileName().toString();
                    if (!name.startsWith(prefix) || !name.endsWith(".bak")
                        || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                        continue;
                    }

                    String suffix = name.substring(prefix.length(), name.length() - 4);
                    if (!suffix.matches("[0-9]+") || file.equals(newest)) {
                        continue;
                    }

                    copies.add(new RecoveryCopy(file, Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS)));
                }
            }

            copies.sort(Comparator.comparing(RecoveryCopy::modified).reversed()
                .thenComparing(RecoveryCopy::path));
            int keep = newest == null ? RECOVERY_LIMIT : RECOVERY_LIMIT - 1;
            for (int index = keep; index < copies.size(); index++) {
                Files.deleteIfExists(copies.get(index).path());
            }
        }
        catch (IOException | SecurityException exception) {

            // Cleanup must never turn a completed save into a reported failure.
            LOGGER.log(System.Logger.Level.WARNING, "Could not prune config recovery copies for " + path, exception);
        }
    }

    private record RecoveryCopy(Path path, FileTime modified) {

    }

    private static void writeAndFlush(Path file, byte[] bytes) throws IOException {

        try (var channel = FileChannel.open(file, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }

            channel.force(true);
        }
    }
}
