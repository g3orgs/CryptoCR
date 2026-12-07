package org.cryptoqr.android;

import android.app.Instrumentation;
import android.content.Context;
import android.net.Uri;

import androidx.test.platform.app.InstrumentationRegistry;

import org.cryptoqr.core.CqrArchive;
import org.cryptoqr.core.CqrCollector;
import org.cryptoqr.core.CqrFrames;
import org.cryptoqr.core.QrPrintLayout;
import org.junit.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

public final class LinuxPdfImportTest {
    @Test public void restoresDenseLinuxPdfWithMissingCodes() throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Context app = instrumentation.getTargetContext();
        Path pdf = Files.createTempFile(app.getCacheDir().toPath(), "cryptoqr-linux-", ".pdf");
        try {
            try (InputStream fixture = instrumentation.getContext().getAssets().open("linux-export.pdf")) {
                Files.copy(fixture, pdf, StandardCopyOption.REPLACE_EXISTING);
            }
            List<String> frames = QrFileReader.read(app.getContentResolver(), Uri.fromFile(pdf.toFile()));
            CqrCollector collector = new CqrCollector();
            byte[] archive = null;
            for (String frame : frames) {
                if (QrPrintLayout.isReserve(frame) || frame.charAt(24) >= '2') {
                    archive = collector.add(frame);
                }
            }
            assertNotNull("QR archive incomplete after dropping two data codes per group", archive);
            assertEquals(CqrFrames.fromArchive(archive, 2).size(), frames.size());

            CqrArchive.RestoredFile result = CqrArchive.decryptFile(archive, "PDF round trip".toCharArray());
            byte[] expected = new byte[10_000];
            new Random(20).nextBytes(expected);
            assertFalse(result.isText);
            assertEquals("Prüfdatei.bin", result.name);
            assertArrayEquals(expected, result.bytes);
        } finally {
            Files.deleteIfExists(pdf);
        }
    }
}
