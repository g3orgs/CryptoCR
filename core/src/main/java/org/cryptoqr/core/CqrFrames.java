package org.cryptoqr.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.CRC32;

/** CQR1/CQR2 transport frames, with up to two parity shards per six data shards. */
public final class CqrFrames {
    public static final int SHARD_BYTES = 432;
    static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";
    private static final SecureRandom RANDOM = new SecureRandom();

    public static List<String> fromArchive(byte[] archive, int reserve) throws NoSuchAlgorithmException {
        if (archive.length < 72 || archive.length > CqrArchive.MAX_INPUT + 4096
                || reserve < 0 || reserve > 2) {
            throw new IllegalArgumentException("Ungültiges Archiv oder Reserveprofil");
        }
        String magic = new String(archive, 0, 4, StandardCharsets.US_ASCII);
        if (!magic.equals("CQR1") && !magic.equals("CQR2")) {
            throw new IllegalArgumentException("Unbekannte Archivversion");
        }
        int dataCount = (archive.length + SHARD_BYTES - 1) / SHARD_BYTES;
        int groups = (dataCount + 5) / 6;
        if (groups > 65536) throw new IllegalArgumentException("Zu viele QR-Gruppen");
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(archive);
        String id = hex(digest, 8);
        List<String> frames = new ArrayList<>(dataCount + groups * reserve);
        for (int group = 0; group < groups; group++) {
            int count = Math.min(6, dataCount - group * 6);
            byte[][] shards = new byte[count + reserve][SHARD_BYTES];
            for (int index = 0; index < count; index++) {
                int start = (group * 6 + index) * SHARD_BYTES;
                if (magic.equals("CQR2") && start + SHARD_BYTES > archive.length) {
                    RANDOM.nextBytes(shards[index]);
                }
                System.arraycopy(archive, start, shards[index], 0,
                        Math.min(SHARD_BYTES, archive.length - start));
                for (int j = 0; j < SHARD_BYTES; j++) {
                    if (reserve >= 1) shards[count][j] ^= shards[index][j];
                    if (reserve == 2) shards[count + 1][j] ^= gfMultiply(index + 1,
                            shards[index][j] & 255);
                }
            }
            for (int index = 0; index < shards.length; index++) {
                String prefix = String.format(Locale.ROOT, "%s%s%04X%X%X%X%08X",
                        magic, id, group, index, count, reserve, archive.length);
                CRC32 crc = new CRC32();
                crc.update(prefix.getBytes(StandardCharsets.US_ASCII));
                crc.update(shards[index]);
                String frame = prefix + String.format(Locale.ROOT, "%08X", crc.getValue())
                        + base45(shards[index]) + "END";
                if (frame.length() != 694) throw new IllegalStateException("QR-Länge ungültig");
                frames.add(frame);
            }
        }
        return frames;
    }

    static int gfMultiply(int left, int right) {
        int value = 0;
        while (right != 0) {
            if ((right & 1) != 0) value ^= left;
            left <<= 1;
            if ((left & 0x100) != 0) left ^= 0x11D;
            right >>>= 1;
        }
        return value;
    }

    static int gfDivide(int numerator, int denominator) {
        if (denominator == 0) throw new IllegalArgumentException("GF-Division durch Null");
        for (int value = 0; value < 256; value++) {
            if (gfMultiply(value, denominator) == numerator) return value;
        }
        throw new IllegalStateException("GF-Inverses fehlt");
    }

    static String hex(byte[] data, int length) {
        StringBuilder text = new StringBuilder(length * 2);
        for (int i = 0; i < length; i++) {
            text.append(String.format(Locale.ROOT, "%02X", data[i] & 255));
        }
        return text.toString();
    }

    private static String base45(byte[] data) {
        StringBuilder out = new StringBuilder(data.length * 3 / 2);
        for (int i = 0; i < data.length; i += 2) {
            int value = ((data[i] & 255) << 8) | (data[i + 1] & 255);
            out.append(ALPHABET.charAt(value % 45));
            out.append(ALPHABET.charAt(value / 45 % 45));
            out.append(ALPHABET.charAt(value / 2025));
        }
        return out.toString();
    }

    static byte[] fromBase45(String encoded) {
        if (encoded.length() != 648) throw new IllegalArgumentException("Base45-Länge ungültig");
        byte[] out = new byte[SHARD_BYTES];
        for (int i = 0, index = 0; i < encoded.length(); i += 3) {
            int a = ALPHABET.indexOf(encoded.charAt(i));
            int b = ALPHABET.indexOf(encoded.charAt(i + 1));
            int c = ALPHABET.indexOf(encoded.charAt(i + 2));
            if (a < 0 || b < 0 || c < 0) throw new IllegalArgumentException("Base45-Zeichen ungültig");
            int value = a + 45 * b + 2025 * c;
            if (value > 65535) throw new IllegalArgumentException("Base45-Wert ungültig");
            out[index++] = (byte) (value >>> 8);
            out[index++] = (byte) value;
        }
        return out;
    }
}
