package org.cryptoqr.android;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Plain-JDK transport check, including all two-code erasures in each group. */
public final class CqrFramesCheck {
    public static void main(String[] args) throws Exception {
        byte[] original = new byte[3457];
        new Random(1).nextBytes(original);
        char[] password = "CQR transport test 123!".toCharArray();
        byte[] legacy = CqrArchive.encrypt(original, password);
        if (Arrays.equals(legacy, CqrArchive.encrypt(original, password))) {
            throw new AssertionError("Fresh salt and nonce missing");
        }
        check(legacy, original, null, password);
        byte[] named = CqrArchive.encryptNamed(original, "notfall-backup.bin", password);
        check(named, original, "notfall-backup.bin", password);
        System.out.println("CQR1/CQR2 frames, padding and parity OK");
    }

    private static void check(byte[] archive, byte[] original, String expectedName,
                              char[] password) throws Exception {
        for (int reserve = 0; reserve <= 2; reserve++) {
            List<String> frames = CqrFrames.fromArchive(archive, reserve);
            if (expectedName != null) {
                long compressed = CompressionSizer.count(new ByteArrayInputStream(original));
                long predicted = PageEstimator.pagesNamed(compressed,
                        CqrArchive.fileNameByteLength(expectedName), 8, reserve);
                long actual = (frames.size() + 7L) / 8;
                if (predicted != actual) throw new AssertionError("Page estimate differs");
            }
            CqrCollector collector = new CqrCollector();
            byte[] result = null;
            for (int i = frames.size() - 1; i >= 0; i--) result = collector.add(frames.get(i));
            if (!Arrays.equals(archive, result)) throw new AssertionError("Round trip failed");
            CqrArchive.RestoredFile restored = CqrArchive.decryptFile(result, password);
            if (!Arrays.equals(original, restored.bytes)
                    || !(expectedName == null ? restored.name == null
                    : expectedName.equals(restored.name))) {
                throw new AssertionError("End-to-end recovery failed");
            }
            if (!Arrays.equals(archive, collector.add(frames.get(0)))) {
                throw new AssertionError("Duplicate changed result");
            }
            if (reserve == 2) {
                for (int base = 0; base < frames.size();) {
                    int groupSize = Character.digit(frames.get(base).charAt(25), 16) + 2;
                    for (int missingA = base; missingA < base + groupSize; missingA++) {
                        for (int missingB = missingA + 1;
                             missingB < base + groupSize; missingB++) {
                            collector.clear();
                            result = null;
                            for (int i = 0; i < frames.size(); i++) {
                                if (i != missingA && i != missingB) result = collector.add(frames.get(i));
                            }
                            if (!Arrays.equals(archive, result)) {
                                throw new AssertionError("Missing " + missingA + "," + missingB);
                            }
                        }
                    }
                    base += groupSize;
                }
            }
            String broken = frames.get(0);
            broken = broken.substring(0, 100) + (broken.charAt(100) == '0' ? '1' : '0')
                    + broken.substring(101);
            try {
                new CqrCollector().add(broken);
                throw new AssertionError("Broken frame accepted");
            } catch (IllegalArgumentException expected) {
                // CRC or Base45 rejects the changed frame.
            }
            if (expectedName != null) checkPadding(archive, frames);
        }
    }

    private static void checkPadding(byte[] archive, List<String> frames) {
        int used = archive.length % CqrFrames.SHARD_BYTES;
        if (used == 0) return;
        int lastData = (archive.length - 1) / CqrFrames.SHARD_BYTES;
        int group = lastData / 6;
        int index = lastData % 6;
        for (String frame : frames) {
            if (Integer.parseInt(frame.substring(20, 24), 16) != group
                    || Character.digit(frame.charAt(24), 16) != index) continue;
            byte[] shard = CqrFrames.fromBase45(frame.substring(43, 691));
            for (int pos = 0; pos < used; pos++) {
                if (shard[pos] != archive[lastData * CqrFrames.SHARD_BYTES + pos]) {
                    throw new AssertionError("Last data shard differs");
                }
            }
            for (int pos = used; pos < shard.length; pos++) {
                if (shard[pos] != 0) return;
            }
            throw new AssertionError("CQR2 last shard still has zero padding");
        }
        throw new AssertionError("Last CQR2 data shard missing");
    }
}
