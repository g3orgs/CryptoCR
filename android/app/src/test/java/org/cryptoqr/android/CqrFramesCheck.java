package org.cryptoqr.android;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Plain-JDK transport check, including all two-code erasures in the first group. */
public final class CqrFramesCheck {
    public static void main(String[] args) throws Exception {
        byte[] original = new byte[3457];
        new Random(1).nextBytes(original);
        char[] password = "CQR1 transport test 123!".toCharArray();
        byte[] archive = CqrArchive.encrypt(original, password);
        if (Arrays.equals(archive, CqrArchive.encrypt(original, password))) {
            throw new AssertionError("Fresh salt and nonce missing");
        }
        for (int reserve = 0; reserve <= 2; reserve++) {
            List<String> frames = CqrFrames.fromArchive(archive, reserve);
            CqrCollector collector = new CqrCollector();
            byte[] result = null;
            for (int i = frames.size() - 1; i >= 0; i--) result = collector.add(frames.get(i));
            if (!Arrays.equals(archive, result)) throw new AssertionError("Round trip failed");
            if (!Arrays.equals(original, CqrArchive.decrypt(result, password))) {
                throw new AssertionError("End-to-end CQR1 recovery failed");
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
        }
        System.out.println("CQR1 frames and parity OK");
    }
}
