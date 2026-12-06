package org.cryptoqr.android;

import java.util.Arrays;
import java.util.Objects;

/** Plain-JDK CQR2 interoperability check against independent Python vectors. */
public final class Cqr2ArchiveVectorCheck {
    public static void main(String[] args) throws Exception {
        byte[] expected = hex(args[0]);
        String fileName = args[1];
        byte[] original = hex(args[2]);
        char[] password = args[3].toCharArray();
        byte[] salt = hex(args[4]);
        byte[] nonce = hex(args[5]);
        boolean isText = fileName.isEmpty();
        if (isText) {
            try (CqrArchive.Password owned = CqrArchive.Password.fromNormalized(args[3])) {
                byte[] archive = CqrArchive.encryptText(original, owned);
                CqrArchive.RestoredFile result = CqrArchive.decryptFile(archive, password);
                if (!result.isText || result.name != null || !Arrays.equals(original, result.bytes)) {
                    throw new AssertionError("Text round trip differs");
                }
            }
        } else if (!Arrays.equals(expected, CqrArchive.encryptNamedWithValues(
                original, fileName, password, salt, nonce))) {
            throw new AssertionError("CQR2 vector encryption differs");
        }
        CqrArchive.RestoredFile restored = CqrArchive.decryptFile(expected, password);
        if (isText != restored.isText || !Objects.equals(isText ? null : fileName, restored.name)
                || !Arrays.equals(original, restored.bytes)) {
            throw new AssertionError("CQR2 filename or bytes differ");
        }
        CqrArchiveIntegrityCheck.verifyRejections(expected, password);
        System.out.println("CQR2 vector OK");
    }

    private static byte[] hex(String value) {
        byte[] bytes = new byte[value.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(value.substring(2 * i, 2 * i + 2), 16);
        }
        return bytes;
    }
}
