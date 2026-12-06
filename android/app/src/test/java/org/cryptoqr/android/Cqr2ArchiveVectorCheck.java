package org.cryptoqr.android;

import java.util.Arrays;

/** Plain-JDK CQR2 interoperability check against independent Python vectors. */
public final class Cqr2ArchiveVectorCheck {
    public static void main(String[] args) throws Exception {
        byte[] expected = hex(args[0]);
        String fileName = args[1];
        byte[] original = hex(args[2]);
        char[] password = args[3].toCharArray();
        byte[] salt = hex(args[4]);
        byte[] nonce = hex(args[5]);
        if (!Arrays.equals(expected, CqrArchive.encryptNamedWithValues(
                original, fileName, password, salt, nonce))) {
            throw new AssertionError("CQR2 vector encryption differs");
        }
        CqrArchive.RestoredFile restored = CqrArchive.decryptFile(expected, password);
        if (!fileName.equals(restored.name) || !Arrays.equals(original, restored.bytes)) {
            throw new AssertionError("CQR2 filename or bytes differ");
        }
        byte[] changed = expected.clone();
        changed[changed.length - 17] ^= 1;
        try {
            CqrArchive.decryptFile(changed, password);
            throw new AssertionError("Changed ciphertext accepted");
        } catch (CqrArchive.AuthenticationException correct) {
            // GCM authenticates both filename and file content.
        }
        changed = expected.clone();
        changed[4] ^= 1;
        try {
            CqrArchive.decryptFile(changed, password);
            throw new AssertionError("Unsupported archive version accepted");
        } catch (CqrArchive.UnsupportedFormatException correct) {
            // Reject unsupported parameters before Argon2id.
        }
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
