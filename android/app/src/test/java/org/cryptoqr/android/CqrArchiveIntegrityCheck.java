package org.cryptoqr.android;

import java.util.Arrays;

/** Negative cases shared by the independent CQR1 and CQR2 reference vectors. */
final class CqrArchiveIntegrityCheck {
    private CqrArchiveIntegrityCheck() { }

    static void verifyRejections(byte[] archive, char[] password) throws Exception {
        // Magic, format, compression, KDF, AEAD, memory, passes and lanes are fixed.
        for (int offset = 0; offset < 20; offset++) {
            try {
                CqrArchive.decryptFile(flippedAt(archive, offset), password);
                throw new AssertionError("Accepted unsupported header at offset " + offset);
            } catch (CqrArchive.UnsupportedFormatException expected) {
                // Unexpected parameters must be rejected before attempting authentication.
            }
        }

        // Both formats are supported and use the same primitive inputs. Changing only
        // these two header bytes isolates the GCM authentication of the header as AAD.
        byte[] otherFormat = archive.clone();
        int version = archive[4] == 1 ? 2 : 1;
        otherFormat[3] = (byte) ('0' + version);
        otherFormat[4] = (byte) version;
        expectAuthenticationFailure("different supported header", otherFormat, password);
        expectAuthenticationFailure("salt", flippedAt(archive, 20), password);
        expectAuthenticationFailure("nonce", flippedAt(archive, 36), password);
        expectAuthenticationFailure("ciphertext", flippedAt(archive, 48), password);
        expectAuthenticationFailure("tag", flippedAt(archive, archive.length - 1), password);
        expectAuthenticationFailure("truncated tag", Arrays.copyOf(archive, archive.length - 1), password);
        expectAuthenticationFailure("wrong password", archive, "wrong password".toCharArray());
    }

    private static byte[] flippedAt(byte[] archive, int offset) {
        byte[] changed = archive.clone();
        changed[offset] ^= 1;
        return changed;
    }

    private static void expectAuthenticationFailure(String field, byte[] archive, char[] password)
            throws Exception {
        try {
            CqrArchive.decryptFile(archive, password);
            throw new AssertionError("Accepted archive with " + field);
        } catch (CqrArchive.AuthenticationException expected) {
            // Structural errors, provider failures and any returned plaintext must fail this test.
        }
    }
}
