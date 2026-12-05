package org.cryptoqr.android;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Run with plain javac to compare the independent Python and Java encoders. */
public final class DemoRoundTripCheck {
    public static void main(String[] args) throws Exception {
        byte[] source = Files.readAllBytes(Path.of(args[0]));
        List<String> pythonFrames = Files.readAllLines(Path.of(args[1]));
        List<String> javaFrames = DemoFrames.fromUtf8(source);
        if (!javaFrames.equals(pythonFrames)) throw new AssertionError("Python/Java frames differ");
        DemoCollector collector = new DemoCollector();
        String restored = null;
        for (int i = pythonFrames.size() - 1; i >= 0; i--) {
            restored = collector.add(pythonFrames.get(i));
        }
        if (!new String(source, java.nio.charset.StandardCharsets.UTF_8).equals(restored)) {
            throw new AssertionError("Restored text differs");
        }
        if (!restored.equals(collector.add(pythonFrames.get(0)))) {
            throw new AssertionError("Duplicate scan changed result");
        }
        String damaged = pythonFrames.get(0);
        damaged = damaged.substring(0, 100) + (damaged.charAt(100) == '0' ? '1' : '0')
                + damaged.substring(101);
        try {
            new DemoCollector().add(damaged);
            throw new AssertionError("Damaged frame accepted");
        } catch (IllegalArgumentException expected) {
            // CRC catches an altered Base45 symbol.
        }
        System.out.println("CQD1 round trip OK: " + pythonFrames.size() + " frames");
    }
}
