package org.cryptoqr.core;

import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

import javax.crypto.BadPaddingException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Versioned CQR1/CQR2 archive core. QR frames and PDF layout are separate. */
public final class CqrArchive {
    public static final int MAX_INPUT = 1_000_000;
    public static final int ARGON_VERSION = Argon2Parameters.ARGON2_VERSION_13;
    public static final int SALT_BYTES = 16;
    public static final int NONCE_BYTES = 12;
    public static final int KEY_BYTES = 32;
    public static final int HEADER_BYTES = 48;
    public static final int TAG_BYTES = 16;
    public static final int MEMORY_KIB = 65536;
    public static final int ITERATIONS = 3;
    public static final int LANES = 4;
    private static final SecureRandom RANDOM = new SecureRandom();

    public static final class AuthenticationException extends IllegalArgumentException {
        public AuthenticationException(BadPaddingException cause) {
            super("Kennwort falsch oder Archiv beschädigt", cause);
        }
    }

    public static final class UnsupportedFormatException extends IllegalArgumentException {
        public UnsupportedFormatException(String message) { super(message); }
    }

    /** One operation owns the mutable UTF-8 bytes from submission through key derivation. */
    public static final class Password implements AutoCloseable {
        private byte[] bytes;
        private boolean cancelled;
        private boolean finished;

        private Password(byte[] bytes) { this.bytes = bytes; }

        public static Password fromNormalized(CharSequence normalized) {
            if (normalized.length() == 0) throw new IllegalArgumentException("Masterkennwort fehlt");
            CharsetEncoder encoder = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPLACE)
                    .onUnmappableCharacter(CodingErrorAction.REPLACE);
            ByteBuffer encoded = ByteBuffer.allocate(Math.multiplyExact(normalized.length(), 3));
            try {
                // Three bytes per UTF-16 code unit cover every UTF-8 input without resizing.
                encoder.encode(CharBuffer.wrap(normalized), encoded, true);
                encoder.flush(encoded);
                return new Password(Arrays.copyOf(encoded.array(), encoded.position()));
            } finally {
                Arrays.fill(encoded.array(), (byte) 0);
            }
        }

        // The JVM uses java.text. Android passes mutable NFC text from ICU.
        public static Password fromChars(char[] chars) {
            return fromNormalized(Normalizer.normalize(CharBuffer.wrap(chars), Normalizer.Form.NFC));
        }

        private synchronized byte[] input() {
            checkActive();
            if (bytes == null) throw new IllegalStateException("Kennwort bereits verwendet");
            return bytes;
        }

        public synchronized void checkActive() {
            if (cancelled) throw new CancellationException();
        }

        /** Commit a completed file before posting its success to the UI thread. */
        public synchronized void finish() {
            checkActive();
            finished = true;
        }

        public synchronized boolean cancel() {
            if (finished) return false;
            cancelled = true;
            close();
            return true;
        }

        @Override public synchronized void close() {
            if (bytes != null) Arrays.fill(bytes, (byte) 0);
            bytes = null;
        }
    }

    public static final class RestoredFile {
        public final byte[] bytes;
        public final String name; // null for pasted text and legacy CQR1.
        public final boolean isText;
        RestoredFile(byte[] bytes, String name, boolean isText) {
            this.bytes = bytes;
            this.name = name;
            this.isText = isText;
        }
    }

    static byte[] encrypt(byte[] input, char[] password) throws Exception {
        byte[] salt = new byte[SALT_BYTES];
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(salt);
        RANDOM.nextBytes(nonce);
        return encryptWithValues(input, password, salt, nonce);
    }

    public static byte[] encryptNamed(byte[] input, String fileName, char[] password) throws Exception {
        try (Password owned = Password.fromChars(password)) {
            return encryptNamed(input, fileName, owned);
        }
    }

    public static byte[] encryptNamed(byte[] input, String fileName, Password password) throws Exception {
        return encryptCqr2(input, encodeName(fileName), password);
    }

    public static byte[] encryptText(byte[] utf8, Password password) throws Exception {
        if (utf8.length > MAX_INPUT) throw new IllegalArgumentException("Text zu groß");
        requireUtf8(utf8);
        return encryptCqr2(utf8, new byte[0], password);
    }

    private static void requireUtf8(byte[] utf8) throws CharacterCodingException {
        CharBuffer checked = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(utf8));
        if (checked.hasArray()) Arrays.fill(checked.array(), '\0');
    }

    private static byte[] encryptCqr2(byte[] input, byte[] name, Password password) throws Exception {
        byte[] salt = new byte[SALT_BYTES];
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(salt);
        RANDOM.nextBytes(nonce);
        return encryptCqr2WithValues(input, name, password, salt, nonce);
    }

    /** Fixed values are permitted only for CQR2 interoperability tests. */
    static byte[] encryptNamedWithValues(byte[] input, String fileName, char[] password,
                                         byte[] salt, byte[] nonce) throws Exception {
        try (Password owned = Password.fromChars(password)) {
            return encryptCqr2WithValues(input, encodeName(fileName), owned, salt, nonce);
        }
    }

    private static byte[] encryptCqr2WithValues(byte[] input, byte[] name, Password password,
                                                byte[] salt, byte[] nonce) throws Exception {
        try {
            return encryptVersion(input, password, salt, nonce, 2, name);
        } finally {
            Arrays.fill(name, (byte) 0);
        }
    }

    /** Fixed values are permitted only for test vectors. Production calls encrypt(). */
    static byte[] encryptWithValues(byte[] input, char[] password, byte[] salt,
                                    byte[] nonce) throws Exception {
        try (Password owned = Password.fromChars(password)) {
            return encryptVersion(input, owned, salt, nonce, 1, null);
        }
    }

    private static byte[] encryptVersion(byte[] input, Password password, byte[] salt,
                                         byte[] nonce, int version, byte[] name) throws Exception {
        if (input.length > MAX_INPUT) throw new IllegalArgumentException("Datei zu groß");
        password.checkActive();
        if (salt.length != SALT_BYTES || nonce.length != NONCE_BYTES) throw new IllegalArgumentException("Salt/Nonce");
        byte[] header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
                .put(new byte[]{'C', 'Q', 'R', (byte) ('0' + version), (byte) version, 1, 1, 1})
                .putInt(MEMORY_KIB).putInt(ITERATIONS).putInt(LANES)
                .put(salt).put(nonce).array();
        byte[] compressed = compress(input);
        ByteBuffer plain = ByteBuffer.allocate(8 + (name == null ? 0 : 2 + name.length)
                + compressed.length).order(ByteOrder.BIG_ENDIAN).putLong(input.length);
        if (name != null) plain.putShort((short) name.length).put(name);
        byte[] plaintext = plain.put(compressed).array();
        Arrays.fill(compressed, (byte) 0);
        byte[] key = null;
        try {
            key = deriveKey(password, salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(TAG_BYTES * Byte.SIZE, nonce));
            cipher.updateAAD(header);
            byte[] encrypted = cipher.doFinal(plaintext);
            byte[] archive = new byte[HEADER_BYTES + encrypted.length];
            System.arraycopy(header, 0, archive, 0, HEADER_BYTES);
            System.arraycopy(encrypted, 0, archive, HEADER_BYTES, encrypted.length);
            return archive;
        } finally {
            if (key != null) Arrays.fill(key, (byte) 0);
            Arrays.fill(plaintext, (byte) 0);
        }
    }

    static byte[] decrypt(byte[] archive, char[] password) throws Exception {
        return decryptFile(archive, password).bytes;
    }

    public static RestoredFile decryptFile(byte[] archive, char[] password) throws Exception {
        try (Password owned = Password.fromChars(password)) {
            return decryptFile(archive, owned);
        }
    }

    public static RestoredFile decryptFile(byte[] archive, Password password) throws Exception {
        if (archive.length < 72 || archive.length > MAX_INPUT + 4096) {
            throw new IllegalArgumentException("Ungültige Archivgröße");
        }
        password.checkActive();
        byte[] header = Arrays.copyOf(archive, HEADER_BYTES);
        ByteBuffer fields = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN);
        if (fields.get() != 'C' || fields.get() != 'Q' || fields.get() != 'R') {
            throw new UnsupportedFormatException("Unbekannte Archivkennung");
        }
        byte magicVersion = fields.get();
        byte formatVersion = fields.get();
        if (!((magicVersion == '1' && formatVersion == 1)
                || (magicVersion == '2' && formatVersion == 2)) || fields.get() != 1
                || fields.get() != 1 || fields.get() != 1
                || fields.getInt() != MEMORY_KIB || fields.getInt() != ITERATIONS
                || fields.getInt() != LANES) {
            throw new UnsupportedFormatException("Unbekannte Archivversion oder Parameter");
        }
        byte[] salt = Arrays.copyOfRange(header, 20, 36);
        byte[] nonce = Arrays.copyOfRange(header, 36, 48);
        byte[] key = deriveKey(password, salt);
        byte[] plaintext;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(TAG_BYTES * Byte.SIZE, nonce));
            cipher.updateAAD(header);
            plaintext = cipher.doFinal(archive, HEADER_BYTES, archive.length - HEADER_BYTES);
        } catch (BadPaddingException error) {
            // AEADBadTagException is a subclass. Some GCM providers report its parent instead.
            throw new AuthenticationException(error);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
        try {
            if (plaintext.length < 16) throw new IllegalArgumentException("Archiv beschädigt");
            long originalLength = ByteBuffer.wrap(plaintext, 0, 8).getLong();
            if (originalLength < 0 || originalLength > MAX_INPUT) {
                throw new IllegalArgumentException("Archiv überschreitet die Ausgabegrenze");
            }
            int payloadOffset = 8;
            String name = null;
            if (formatVersion == 2) {
                if (plaintext.length < 18) throw new IllegalArgumentException("CQR2-Dateiname fehlt");
                int nameLength = ((plaintext[8] & 255) << 8) | (plaintext[9] & 255);
                if (nameLength > 255 || 10 + nameLength + 8 > plaintext.length) {
                    throw new IllegalArgumentException("CQR2-Dateiname beschädigt");
                }
                if (nameLength > 0) {
                    try {
                        name = StandardCharsets.UTF_8.newDecoder()
                                .decode(ByteBuffer.wrap(plaintext, 10, nameLength)).toString();
                    } catch (CharacterCodingException error) {
                        throw new IllegalArgumentException("CQR2-Dateiname ungültig", error);
                    }
                    validateName(name);
                }
                payloadOffset = 10 + nameLength;
            }
            byte[] data = decompress(plaintext, payloadOffset,
                    plaintext.length - payloadOffset, (int) originalLength);
            boolean isText = formatVersion == 2 && name == null;
            if (isText) {
                try {
                    requireUtf8(data);
                } catch (CharacterCodingException error) {
                    Arrays.fill(data, (byte) 0);
                    throw new IllegalArgumentException("Ungültiger UTF-8-Text", error);
                }
            }
            return new RestoredFile(data, name, isText);
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
    }

    public static int fileNameByteLength(String fileName) {
        return encodeName(fileName).length;
    }

    private static byte[] encodeName(String fileName) {
        validateName(fileName);
        byte[] encoded = fileName.getBytes(StandardCharsets.UTF_8);
        if (encoded.length > 255 || !new String(encoded, StandardCharsets.UTF_8).equals(fileName)) {
            throw new IllegalArgumentException("Dateiname zu lang oder ungültig");
        }
        return encoded;
    }

    private static void validateName(String fileName) {
        if (fileName == null || fileName.isEmpty() || fileName.equals(".")
                || fileName.equals("..")) {
            throw new IllegalArgumentException("Originaldateiname fehlt");
        }
        for (int i = 0; i < fileName.length(); i++) {
            char character = fileName.charAt(i);
            if (character == '/' || character == '\\' || character < 32 || character == 127) {
                throw new IllegalArgumentException("Dateiname enthält Pfad- oder Steuerzeichen");
            }
        }
    }

    private static byte[] deriveKey(Password password, byte[] salt) {
        byte[] key = new byte[KEY_BYTES];
        boolean derived = false;
        try {
            Argon2Parameters parameters = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(ARGON_VERSION)
                    .withMemoryAsKB(MEMORY_KIB).withIterations(ITERATIONS)
                    .withParallelism(LANES).withSalt(salt).build();
            Argon2BytesGenerator generator = new Argon2BytesGenerator();
            generator.init(parameters);
            generator.generateBytes(password.input(), key);
            // Cancellation can wipe the input while the provider is running. Discard its result.
            password.checkActive();
            derived = true;
            return key;
        } finally {
            password.close();
            if (!derived) Arrays.fill(key, (byte) 0);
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
