package org.cryptoqr.linux;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

final class LinuxOutput {
    @FunctionalInterface
    interface Writer {
        void write(OutputStream output) throws IOException;
    }

    private LinuxOutput() {}

    static Path save(Path directory, String name, Writer writer) throws IOException {
        Path filename = Path.of(name);
        if (filename.isAbsolute() || filename.getNameCount() != 1
                || !filename.toString().equals(name) || name.isEmpty()
                || ".".equals(name) || "..".equals(name)) {
            throw new IOException("Invalid output name");
        }
        Files.createDirectories(directory);
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        for (int copy = 0; copy < 10_000; copy++) {
            String candidate = copy == 0 ? name : suffixed(stem, extension, " (" + copy + ")");
            Path target = directory.resolve(candidate);
            OutputStream created;
            try {
                created = Channels.newOutputStream(Files.newByteChannel(target,
                        Set.of(StandardOpenOption.WRITE, StandardOpenOption.CREATE_NEW),
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))));
            } catch (FileAlreadyExistsException exists) {
                continue;
            }
            try (OutputStream output = created) {
                writer.write(output);
            } catch (IOException | RuntimeException error) {
                try {
                    Files.deleteIfExists(target);
                } catch (IOException cleanup) {
                    error.addSuppressed(cleanup);
                }
                throw error;
            }
            return target;
        }
        throw new IOException("No output name available");
    }

    private static String suffixed(String stem, String extension, String suffix) {
        // Linux filename limits count UTF-8 bytes. Preserve the extension where space permits.
        int max = 255 - suffix.length();
        if (extension.getBytes(StandardCharsets.UTF_8).length >= max) {
            stem += extension;
            extension = "";
        }
        max -= extension.getBytes(StandardCharsets.UTF_8).length;
        while (stem.getBytes(StandardCharsets.UTF_8).length > max) {
            stem = stem.substring(0, stem.offsetByCodePoints(stem.length(), -1));
        }
        return stem + suffix + extension;
    }
}
