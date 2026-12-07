package org.cryptoqr.linux;

import org.cryptoqr.core.CqrArchive;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class LinuxClipboard {
    private LinuxClipboard() {}

    static String readText() throws IOException, InterruptedException {
        byte[] text = transfer(List.of("wl-paste", "--no-newline", "--type", "text"),
                List.of("xclip", "-selection", "clipboard", "-out"), null);
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(text)).toString();
        } finally {
            Arrays.fill(text, (byte) 0);
        }
    }

    static void copyText(byte[] text) throws IOException, InterruptedException {
        transfer(List.of("wl-copy", "--type", "text/plain"), List.of("xclip", "-selection", "clipboard"), text);
    }

    private static byte[] transfer(List<String> wayland, List<String> x11, byte[] input)
            throws IOException, InterruptedException {
        List<List<String>> commands = System.getenv("WAYLAND_DISPLAY") != null
                ? List.of(wayland, x11) : List.of(x11, wayland);
        for (List<String> command : commands) {
            try {
                return run(command, input);
            } catch (TooLarge error) {
                throw error;
            } catch (IOException ignored) {
                // Try the other clipboard backend.
            }
        }
        throw new IOException("No clipboard backend responded");
    }

    private static byte[] run(List<String> command, byte[] input) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD);
        if (input != null) builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process process = builder.start();
        // Bound pipe reads and writes even if the desktop clipboard owner stops responding.
        process.onExit().orTimeout(3, TimeUnit.SECONDS).exceptionally(error -> process.destroyForcibly());
        byte[] output = new byte[0];
        try {
            try (OutputStream stdin = process.getOutputStream()) {
                if (input != null) stdin.write(input);
            }
            if (input == null) {
                try (InputStream stdout = process.getInputStream()) {
                    output = stdout.readNBytes(CqrArchive.MAX_INPUT + 1);
                }
                if (output.length > CqrArchive.MAX_INPUT) throw new TooLarge();
            }
            if (process.waitFor() != 0) throw new IOException("Clipboard command failed");
            return output;
        } catch (IOException | InterruptedException error) {
            Arrays.fill(output, (byte) 0);
            throw error;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    static final class TooLarge extends IOException {}
}
