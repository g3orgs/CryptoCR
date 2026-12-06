package org.cryptoqr.android;

import java.util.Arrays;

/** Plain-JDK interoperability check; arguments come from vectors/cqr1-v1.json. */
public final class CqrArchiveVectorCheck {
    public static void main(String[] args) throws Exception {
        byte[] expected = hex(args[0]);
        byte[] original = hex(args[2]);
        char[] password = args[1].toCharArray();
        byte[] salt = hex(args[3]);
        byte[] nonce = hex(args[4]);
        CqrArchive.RestoredFile restored = CqrArchive.decryptFile(expected, password);
        if (restored.isText || restored.name != null || !Arrays.equals(original, restored.bytes)) {
            throw new AssertionError("Vector decryption differs");
        }
        if (!Arrays.equals(expected,
                CqrArchive.encryptWithValues(original, password, salt, nonce))) {
            throw new AssertionError("Vector encryption differs");
        }
        CqrArchiveIntegrityCheck.verifyRejections(expected, password);
        System.out.println("CQR1 vector OK");
    }

    private static byte[] hex(String value) {
        byte[] bytes = new byte[value.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(value.substring(2 * i, 2 * i + 2), 16);
        }
        return bytes;
    }
}
