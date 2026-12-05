package org.cryptoqr.android;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.DeflaterOutputStream;

/** Counts a zlib stream without retaining sensitive source or compressed bytes. */
public final class CompressionSizer {
    private CompressionSizer() {}

    public static long count(InputStream input) throws IOException {
        CountingOutputStream counter = new CountingOutputStream();
        try (DeflaterOutputStream compressed = new DeflaterOutputStream(counter)) {
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (read > 0) {
                    compressed.write(buffer, 0, read);
                }
            }
        }
        return counter.count;
    }

    private static final class CountingOutputStream extends OutputStream {
        private long count;

        @Override
        public void write(int oneByte) {
            count++;
        }

        @Override
        public void write(byte[] bytes, int offset, int length) {
            count += length;
        }
    }
}
