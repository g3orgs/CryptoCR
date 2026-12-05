package org.cryptoqr.android;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.zip.CRC32;

/** Writer for unencrypted CQD1 test frames. */
final class DemoFrames {
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";
    private static final int SHARD_BYTES = 432;

    static List<String> fromUtf8(byte[] data) throws Exception {
        if (data.length < 1 || data.length > 1_000_000) {
            throw new IllegalArgumentException("Demo-Text muss 1 bis 1.000.000 Bytes haben");
        }
        StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data));
        int count = (data.length + SHARD_BYTES - 1) / SHARD_BYTES;
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder id = new StringBuilder(16);
        for (int i = 0; i < 8; i++) id.append(String.format(Locale.ROOT, "%02X", digest[i] & 255));
        List<String> frames = new ArrayList<>(count);
        for (int position = 0; position < count; position++) {
            int group = position / 6;
            int index = position % 6;
            int groupSize = Math.min(6, count - group * 6);
            byte[] shard = Arrays.copyOfRange(data, position * SHARD_BYTES,
                    Math.min(data.length, (position + 1) * SHARD_BYTES));
            if (shard.length < SHARD_BYTES) {
                int original = shard.length;
                shard = Arrays.copyOf(shard, SHARD_BYTES);
                int counter = 0;
                for (int offset = original; offset < SHARD_BYTES;) {
                    MessageDigest paddingHash = MessageDigest.getInstance("SHA-256");
                    paddingHash.update(data);
                    paddingHash.update(new byte[] {
                            (byte) (counter >>> 24), (byte) (counter >>> 16),
                            (byte) (counter >>> 8), (byte) counter
                    });
                    byte[] pad = paddingHash.digest();
                    int copy = Math.min(pad.length, SHARD_BYTES - offset);
                    System.arraycopy(pad, 0, shard, offset, copy);
                    offset += copy;
                    counter++;
                }
            }
            String prefix = String.format(Locale.ROOT, "CQD1%s%04X%X%X0%08X",
                    id, group, index, groupSize, data.length);
            CRC32 crc = new CRC32();
            crc.update(prefix.getBytes(StandardCharsets.US_ASCII));
            crc.update(shard);
            String frame = prefix + String.format(Locale.ROOT, "%08X", crc.getValue())
                    + base45(shard) + "END";
            if (frame.length() != 694) throw new IllegalStateException("Ungültige Frame-Länge");
            frames.add(frame);
        }
        return frames;
    }

    private static String base45(byte[] data) {
        StringBuilder out = new StringBuilder(data.length * 3 / 2);
        for (int i = 0; i < data.length; i += 2) {
            if (i + 1 < data.length) {
                int value = ((data[i] & 255) << 8) | (data[i + 1] & 255);
                out.append(ALPHABET.charAt(value % 45));
                out.append(ALPHABET.charAt(value / 45 % 45));
                out.append(ALPHABET.charAt(value / 2025));
            } else {
                int value = data[i] & 255;
                out.append(ALPHABET.charAt(value % 45));
                out.append(ALPHABET.charAt(value / 45));
            }
        }
        return out.toString();
    }
}
