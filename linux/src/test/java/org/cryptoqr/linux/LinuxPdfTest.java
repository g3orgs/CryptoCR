package org.cryptoqr.linux;

import org.junit.Test;
import org.cryptoqr.core.CqrArchive;
import org.cryptoqr.core.CqrCollector;
import org.cryptoqr.core.CqrFrames;
import org.cryptoqr.core.PrintGrid;
import org.cryptoqr.core.QrPrintLayout;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Exercises public demo import and multi-page vector PDF export with missing QR frames. */
public final class LinuxPdfTest {
    private static final Path DEMO = Path.of(System.getProperty("cryptoqr.repo"), "Doku/demo");

    @Test
    public void restoresPublicDemoPdf() throws Exception {
        checkDemo(DEMO.resolve("CryptoQR-Demo.pdf"));
    }

    @Test
    public void restoresPublicDemoImage() throws Exception {
        checkDemo(DEMO.resolve("CryptoQR-Demo.png"));
    }

    private static void checkDemo(Path file) throws Exception {
        CqrArchive.RestoredFile result = CqrArchive.decryptFile(
                collect(LinuxQrFiles.read(file)), "Hallo-CryptoQR".toCharArray());
        String text = new String(result.bytes, StandardCharsets.UTF_8);
        if (!result.isText || !text.equals("Hallo von CryptoQR!\nDu hast diesen Text aus einem QR-Code entschlüsselt.")) {
            throw new AssertionError("Wrong result from public demo " + file);
        }
    }

    @Test
    public void restoresDensePdfWithMissingCodes() throws Exception {
        byte[] source = new byte[10_000];
        new Random(20).nextBytes(source);
        String name = "Prüfdatei.bin";
        String password = "PDF round trip";
        byte[] archive = CqrArchive.encryptNamed(source, name, password.toCharArray());
        Path pdf = Files.createTempFile("cryptoqr-dense-", ".pdf");
        try {
            try (OutputStream output = Files.newOutputStream(pdf)) {
                LinuxQrFiles.writeEncrypted(archive, PrintGrid.FOUR_BY_FOUR, 2, output, Locale.GERMAN);
            }
            List<Integer> pages = new ArrayList<>();
            List<String> frames = LinuxQrFiles.read(pdf, pages::add);
            int expected = CqrFrames.fromArchive(archive, 2).size();
            if (pages.size() < 2 || frames.size() != expected) {
                throw new AssertionError("Expected " + expected + " QR codes across multiple pages, read "
                        + frames.size() + " codes on " + pages.size() + " pages");
            }
            frames.removeIf(frame -> !QrPrintLayout.isReserve(frame) && frame.charAt(24) < '2');
            Collections.reverse(frames);
            CqrArchive.RestoredFile result = CqrArchive.decryptFile(collect(frames), password.toCharArray());
            if (result.isText || !name.equals(result.name) || !Arrays.equals(source, result.bytes)) {
                throw new AssertionError("Restored file name or contents differ");
            }
            String fixturePath = System.getProperty("cryptoqr.linuxPdfFixture");
            if (fixturePath != null) {
                Path fixture = Path.of(fixturePath);
                Files.createDirectories(fixture.getParent());
                Files.copy(pdf, fixture, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(pdf);
        }
    }

    private static byte[] collect(List<String> frames) throws Exception {
        CqrCollector collector = new CqrCollector();
        byte[] archive = null;
        for (String frame : frames) archive = collector.add(frame);
        if (archive == null) throw new AssertionError("QR archive incomplete");
        return archive;
    }
}
