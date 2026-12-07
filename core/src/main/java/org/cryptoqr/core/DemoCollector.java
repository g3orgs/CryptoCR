package org.cryptoqr.core;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;

/** CQD1 is an explicitly unencrypted print/scan test format, never a backup format. */
public final class DemoCollector {
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";
    private static final int SHARD_BYTES = 432;
    private final Map<Integer, byte[]> shards = new HashMap<>();
    private String archiveId;
    private int length = -1;

    public String add(String scanned) throws Exception {
        String frame = scanned.trim();
        if (frame.length() != 694 || !frame.startsWith("CQD1") || !frame.endsWith("END")) {
            throw new IllegalArgumentException("Kein vollständiger CQD1-Democode");
        }
        String id = frame.substring(4, 20);
        int group = hex(frame, 20, 24);
        int index = hex(frame, 24, 25);
        int groupSize = hex(frame, 25, 26);
        int reserve = hex(frame, 26, 27);
        long totalLength = Long.parseLong(frame.substring(27, 35), 16);
        long expectedCrc = Long.parseLong(frame.substring(35, 43), 16);
        if (totalLength < 1 || totalLength > 1_000_000 || reserve != 0) {
            throw new IllegalArgumentException("Ungültige Demo-Metadaten");
        }
        int count = (int) ((totalLength + SHARD_BYTES - 1) / SHARD_BYTES);
        int groups = (count + 5) / 6;
        int expectedGroupSize = Math.min(6, count - group * 6);
        if (group < 0 || group >= groups || groupSize != expectedGroupSize || index >= groupSize) {
            throw new IllegalArgumentException("Ungültige Blocknummer");
        }
        byte[] shard = decodeBase45(frame.substring(43, 691));
        if (shard.length != SHARD_BYTES) throw new IllegalArgumentException("Ungültige Blocklänge");
        CRC32 crc = new CRC32();
        crc.update(frame.substring(0, 35).getBytes(StandardCharsets.US_ASCII));
        crc.update(shard);
        if (crc.getValue() != expectedCrc) throw new IllegalArgumentException("QR-Block beschädigt");
        if (archiveId != null && (!archiveId.equals(id) || length != totalLength)) {
            throw new IllegalArgumentException("Code gehört zu einem anderen Ausdruck");
        }
        int position = group * 6 + index;
        byte[] old = shards.get(position);
        if (old != null && !Arrays.equals(old, shard)) {
            throw new IllegalArgumentException("Widersprüchlicher QR-Block");
        }
        archiveId = id;
        length = (int) totalLength;
        shards.put(position, shard);
        return result();
    }

    public int collected() { return shards.size(); }
    public int total() { return length < 0 ? 0 : (length + SHARD_BYTES - 1) / SHARD_BYTES; }
    public void clear() { shards.clear(); archiveId = null; length = -1; }

    private String result() throws Exception {
        if (shards.size() != total()) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream(total() * SHARD_BYTES);
        for (int i = 0; i < total(); i++) {
            byte[] shard = shards.get(i);
            if (shard == null) return null;
            out.write(shard);
        }
        byte[] restored = Arrays.copyOf(out.toByteArray(), length);
        String digest = hexBytes(MessageDigest.getInstance("SHA-256").digest(restored), 8);
        if (!digest.equals(archiveId)) throw new IllegalArgumentException("Dateiprüfsumme stimmt nicht");
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(restored)).toString();
        } catch (CharacterCodingException error) {
            throw new IllegalArgumentException("Demo enthält keinen gültigen UTF-8-Text", error);
        }
    }

    private static int hex(String frame, int from, int to) {
        return Integer.parseInt(frame.substring(from, to), 16);
    }

    private static String hexBytes(byte[] bytes, int count) {
        StringBuilder text = new StringBuilder(count * 2);
        for (int i = 0; i < count; i++) text.append(String.format(java.util.Locale.ROOT, "%02X", bytes[i] & 255));
        return text.toString();
    }

    private static byte[] decodeBase45(String encoded) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(encoded.length() * 2 / 3);
        for (int i = 0; i < encoded.length();) {
            int remaining = encoded.length() - i;
            if (remaining == 1) throw new IllegalArgumentException("Base45-Länge ungültig");
            int a = ALPHABET.indexOf(encoded.charAt(i++));
            int b = ALPHABET.indexOf(encoded.charAt(i++));
            int c = remaining >= 3 ? ALPHABET.indexOf(encoded.charAt(i++)) : 0;
            if (a < 0 || b < 0 || c < 0) throw new IllegalArgumentException("Base45-Zeichen ungültig");
            int value = a + b * 45 + c * 2025;
            if (remaining >= 3) {
                if (value > 65535) throw new IllegalArgumentException("Base45-Wert ungültig");
                out.write(value >> 8);
            } else if (value > 255) {
                throw new IllegalArgumentException("Base45-Wert ungültig");
            }
            out.write(value & 255);
        }
        return out.toByteArray();
    }
}
