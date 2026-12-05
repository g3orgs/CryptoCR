package org.cryptoqr.android;

import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Byte-exact CQR1 archive core. QR frames and PDF layout are separate. */
final class CqrArchive {
    static final int MAX_INPUT = 1_000_000;
    private static final int HEADER_BYTES = 48;
    private static final int TAG_BYTES = 16;
    private static final int MEMORY_KIB = 65536;
    private static final int ITERATIONS = 3;
    private static final int LANES = 4;
    private static final SecureRandom RANDOM = new SecureRandom();

    static byte[] encrypt(byte[] input, char[] password) throws Exception {
        byte[] salt = new byte[16];
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(salt);
        RANDOM.nextBytes(nonce);
        return encryptWithValues(input, password, salt, nonce);
    }

    /** Fixed values are permitted only for test vectors. Production calls encrypt(). */
    static byte[] encryptWithValues(byte[] input, char[] password, byte[] salt,
                                    byte[] nonce) throws Exception {
        if (input.length > MAX_INPUT) throw new IllegalArgumentException("Datei zu groß");
        if (password.length == 0) throw new IllegalArgumentException("Masterkennwort fehlt");
        if (salt.length != 16 || nonce.length != 12) throw new IllegalArgumentException("Salt/Nonce");
        byte[] header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
                .put(new byte[]{'C', 'Q', 'R', '1', 1, 1, 1, 1})
                .putInt(MEMORY_KIB).putInt(ITERATIONS).putInt(LANES)
                .put(salt).put(nonce).array();
        byte[] compressed = compress(input);
        byte[] plaintext = ByteBuffer.allocate(8 + compressed.length).order(ByteOrder.BIG_ENDIAN)
                .putLong(input.length).put(compressed).array();
        Arrays.fill(compressed, (byte) 0);
        byte[] key = deriveKey(password, salt);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, nonce));
            cipher.updateAAD(header);
            byte[] encrypted = cipher.doFinal(plaintext);
            byte[] archive = new byte[HEADER_BYTES + encrypted.length];
            System.arraycopy(header, 0, archive, 0, HEADER_BYTES);
            System.arraycopy(encrypted, 0, archive, HEADER_BYTES, encrypted.length);
            return archive;
        } finally {
            Arrays.fill(key, (byte) 0);
            Arrays.fill(plaintext, (byte) 0);
        }
    }

    static byte[] decrypt(byte[] archive, char[] password) throws Exception {
        if (archive.length < 72 || archive.length > MAX_INPUT + 4096) {
            throw new IllegalArgumentException("Ungültige Archivgröße");
        }
        if (password.length == 0) throw new IllegalArgumentException("Masterkennwort fehlt");
        byte[] header = Arrays.copyOf(archive, HEADER_BYTES);
        ByteBuffer fields = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN);
        if (fields.get() != 'C' || fields.get() != 'Q' || fields.get() != 'R'
                || fields.get() != '1' || fields.get() != 1 || fields.get() != 1
                || fields.get() != 1 || fields.get() != 1
                || fields.getInt() != MEMORY_KIB || fields.getInt() != ITERATIONS
                || fields.getInt() != LANES) {
            throw new IllegalArgumentException("Unbekannte CQR1-Version oder Parameter");
        }
        byte[] salt = Arrays.copyOfRange(header, 20, 36);
        byte[] nonce = Arrays.copyOfRange(header, 36, 48);
        byte[] key = deriveKey(password, salt);
        byte[] plaintext;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, nonce));
            cipher.updateAAD(header);
            plaintext = cipher.doFinal(archive, HEADER_BYTES, archive.length - HEADER_BYTES);
        } catch (AEADBadTagException error) {
            throw new IllegalArgumentException("Kennwort falsch oder Archiv beschädigt");
        } finally {
            Arrays.fill(key, (byte) 0);
        }
        try {
            if (plaintext.length < 16) throw new IllegalArgumentException("Archiv beschädigt");
            long originalLength = ByteBuffer.wrap(plaintext, 0, 8).getLong();
            if (originalLength < 0 || originalLength > MAX_INPUT) {
                throw new IllegalArgumentException("Archiv überschreitet die Ausgabegrenze");
            }
            return decompress(plaintext, 8, plaintext.length - 8, (int) originalLength);
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
    }

    private static byte[] deriveKey(char[] password, byte[] salt) {
        String normalized = Normalizer.normalize(new String(password), Normalizer.Form.NFC);
        byte[] input = normalized.getBytes(StandardCharsets.UTF_8);
        byte[] key = new byte[32];
        Argon2Parameters parameters = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(MEMORY_KIB).withIterations(ITERATIONS)
                .withParallelism(LANES).withSalt(salt).build();
        try {
            Argon2BytesGenerator generator = new Argon2BytesGenerator();
            generator.init(parameters);
            generator.generateBytes(input, key);
            return key;
        } finally {
            Arrays.fill(input, (byte) 0);
        }
    }

    private static byte[] compress(byte[] input) {
        Deflater deflater = new Deflater(6);
        deflater.setInput(input);
        deflater.finish();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        try {
            while (!deflater.finished()) {
                int count = deflater.deflate(buffer);
                if (count == 0) throw new IllegalStateException("Kompression fehlgeschlagen");
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static byte[] decompress(byte[] input, int offset, int length,
                                     int expectedLength) throws DataFormatException {
        Inflater inflater = new Inflater();
        inflater.setInput(input, offset, length);
        ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(expectedLength, 8192));
        byte[] buffer = new byte[8192];
        try {
            while (!inflater.finished()) {
                int count = inflater.inflate(buffer);
                if (count > 0) {
                    if (output.size() + count > expectedLength) {
                        throw new IllegalArgumentException("Archivlänge stimmt nicht");
                    }
                    output.write(buffer, 0, count);
                } else if (inflater.finished()) {
                    break;
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    throw new IllegalArgumentException("zlib-Stream beschädigt");
                } else {
                    throw new IllegalArgumentException("zlib-Stream blockiert");
                }
            }
            if (inflater.getRemaining() != 0 || output.size() != expectedLength) {
                throw new IllegalArgumentException("Archivlänge stimmt nicht");
            }
            return output.toByteArray();
        } finally {
            inflater.end();
        }
    }
}
