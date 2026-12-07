package org.cryptoqr.core;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** CQR1 has no filename field; choose an editable default from restored bytes. */
public final class RestoredFileType {
    static boolean isText(byte[] bytes) {
        for (byte value : bytes) if (value == 0) return false;
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException error) {
            return false;
        }
    }

    public static String name(byte[] bytes) {
        return isText(bytes) ? "CryptoQR-Wiederhergestellt.txt"
                : "CryptoQR-Wiederhergestellt.bin";
    }

    static String mime(byte[] bytes) {
        return isText(bytes) ? "text/plain" : "application/octet-stream";
    }
}
