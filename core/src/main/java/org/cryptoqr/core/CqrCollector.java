package org.cryptoqr.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;

/** Collects CQR1/CQR2 codes in any order and reconstructs missing shards. */
public final class CqrCollector {
    private final Map<Integer, Map<Integer, byte[]>> groups = new HashMap<>();
    private String id;
    private String magic;
    private int length = -1;
    private int reserve = -1;
    private int collected;

    public byte[] add(String scanned) throws Exception {
        String frame = scanned.trim();
        if (frame.length() != 694 || !(frame.startsWith("CQR1") || frame.startsWith("CQR2"))
                || !frame.endsWith("END")
                || !frame.substring(4, 43).matches("[0-9A-F]+")) {
            throw new IllegalArgumentException("Kein vollständiger CQR1-Code");
        }
        String frameId = frame.substring(4, 20);
        String frameMagic = frame.substring(0, 4);
        int group = parse(frame, 20, 24);
        int index = parse(frame, 24, 25);
        int count = parse(frame, 25, 26);
        int frameReserve = parse(frame, 26, 27);
        long frameLength = Long.parseLong(frame.substring(27, 35), 16);
        long expectedCrc = Long.parseLong(frame.substring(35, 43), 16);
        if (frameLength < 72 || frameLength > CqrArchive.MAX_INPUT + 4096
                || frameReserve > 2) throw new IllegalArgumentException("Ungültige QR-Metadaten");
        int dataCount = ((int) frameLength + CqrFrames.SHARD_BYTES - 1) / CqrFrames.SHARD_BYTES;
        int groupCount = (dataCount + 5) / 6;
        if (group >= groupCount || count != Math.min(6, dataCount - group * 6)
                || index >= count + frameReserve) {
            throw new IllegalArgumentException("Ungültige Blocknummer");
        }
        byte[] shard = CqrFrames.fromBase45(frame.substring(43, 691));
        CRC32 crc = new CRC32();
        crc.update(frame.substring(0, 35).getBytes(StandardCharsets.US_ASCII));
        crc.update(shard);
        if (crc.getValue() != expectedCrc) throw new IllegalArgumentException("QR-Block beschädigt");
        if (id != null && (!id.equals(frameId) || !magic.equals(frameMagic) || length != frameLength
                || reserve != frameReserve)) {
            throw new IllegalArgumentException("Code gehört zu einem anderen Ausdruck");
        }
        Map<Integer, byte[]> current = groups.computeIfAbsent(group, ignored -> new HashMap<>());
        byte[] previous = current.get(index);
        if (previous != null && !Arrays.equals(previous, shard)) {
            throw new IllegalArgumentException("Widersprüchlicher QR-Block");
        }
        if (previous == null) {
            current.put(index, shard);
            collected++;
        }
        id = frameId;
        magic = frameMagic;
        length = (int) frameLength;
        reserve = frameReserve;
        return result();
    }

    public int collected() { return collected; }
    public int total() {
        if (length < 0) return 0;
        int dataCount = (length + CqrFrames.SHARD_BYTES - 1) / CqrFrames.SHARD_BYTES;
        return dataCount + ((dataCount + 5) / 6) * reserve;
    }
    public void clear() { groups.clear(); id = null; magic = null; length = -1; reserve = -1; collected = 0; }

    private byte[] result() throws Exception {
        int dataCount = (length + CqrFrames.SHARD_BYTES - 1) / CqrFrames.SHARD_BYTES;
        int groupCount = (dataCount + 5) / 6;
        ByteArrayOutputStream output = new ByteArrayOutputStream(dataCount * CqrFrames.SHARD_BYTES);
        for (int group = 0; group < groupCount; group++) {
            int count = Math.min(6, dataCount - group * 6);
            Map<Integer, byte[]> found = groups.get(group);
            if (found == null || found.size() < count) return null;
            byte[][] data = new byte[count][];
            int[] missing = new int[2];
            int missingCount = 0;
            for (int index = 0; index < count; index++) {
                data[index] = found.get(index);
                if (data[index] == null) {
                    if (missingCount == 2) return null;
                    missing[missingCount++] = index;
                }
            }
            if (missingCount == 1) {
                int target = missing[0];
                byte[] p0 = found.get(count);
                byte[] p1 = found.get(count + 1);
                if (p0 == null && p1 == null) return null;
                byte[] recovered = new byte[CqrFrames.SHARD_BYTES];
                for (int pos = 0; pos < recovered.length; pos++) {
                    int value = p0 != null ? p0[pos] & 255 : p1[pos] & 255;
                    for (int index = 0; index < count; index++) {
                        if (index != target) value ^= p0 != null
                                ? data[index][pos] & 255
                                : CqrFrames.gfMultiply(index + 1, data[index][pos] & 255);
                    }
                    recovered[pos] = (byte) (p0 != null ? value
                            : CqrFrames.gfDivide(value, target + 1));
                }
                data[target] = recovered;
            } else if (missingCount == 2) {
                byte[] p0 = found.get(count);
                byte[] p1 = found.get(count + 1);
                if (p0 == null || p1 == null) return null;
                int first = missing[0], second = missing[1];
                byte[] a = new byte[CqrFrames.SHARD_BYTES];
                byte[] b = new byte[CqrFrames.SHARD_BYTES];
                for (int pos = 0; pos < a.length; pos++) {
                    int sum = p0[pos] & 255;
                    int weighted = p1[pos] & 255;
                    for (int index = 0; index < count; index++) {
                        if (data[index] == null) continue;
                        sum ^= data[index][pos] & 255;
                        weighted ^= CqrFrames.gfMultiply(index + 1, data[index][pos] & 255);
                    }
                    int recoveredB = CqrFrames.gfDivide(
                            weighted ^ CqrFrames.gfMultiply(first + 1, sum),
                            (first + 1) ^ (second + 1));
                    b[pos] = (byte) recoveredB;
                    a[pos] = (byte) (sum ^ recoveredB);
                }
                data[first] = a;
                data[second] = b;
            }
            for (byte[] shard : data) output.write(shard);
        }
        byte[] archive = Arrays.copyOf(output.toByteArray(), length);
        if (!new String(archive, 0, 4, StandardCharsets.US_ASCII).equals(magic)) {
            throw new IllegalArgumentException("Archivversion stimmt nicht");
        }
        String actualId = CqrFrames.hex(MessageDigest.getInstance("SHA-256").digest(archive), 8);
        if (!actualId.equals(id)) throw new IllegalArgumentException("Archiv-Prüfsumme stimmt nicht");
        return archive;
    }

    private static int parse(String frame, int from, int to) {
        return Integer.parseInt(frame.substring(from, to), 16);
    }
}
