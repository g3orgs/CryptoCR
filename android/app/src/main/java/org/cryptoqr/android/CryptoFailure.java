package org.cryptoqr.android;

import org.cryptoqr.core.CqrArchive;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.ProviderException;
import java.util.zip.DataFormatException;

import javax.crypto.NoSuchPaddingException;

/** Map only known error types and the actual stage, never provider messages or user data. */
final class CryptoFailure {
    enum Stage { READ, ENCRYPT, DECRYPT, WRITE }

    static final class InputLimitException extends IOException { }

    static int message(Exception error, Stage stage, boolean encrypting) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof CqrArchive.AuthenticationException) return R.string.feedback_auth_error;
            if (cause instanceof CqrArchive.UnsupportedFormatException) return R.string.feedback_unsupported;
            if (cause instanceof NoSuchAlgorithmException || cause instanceof NoSuchPaddingException) {
                return R.string.feedback_crypto_unavailable;
            }
            if (cause instanceof InvalidKeyException || cause instanceof InvalidAlgorithmParameterException) {
                return R.string.feedback_crypto_parameters;
            }
            if (cause instanceof GeneralSecurityException || cause instanceof ProviderException) {
                return R.string.feedback_crypto_failure;
            }
            if (cause instanceof SecurityException && stage == Stage.WRITE) {
                return R.string.feedback_no_write_access;
            }
            if (cause instanceof InputLimitException) return R.string.feedback_input_limit;
        }
        if (stage == Stage.READ) return R.string.feedback_input_error;
        if (stage == Stage.WRITE && (error instanceof IOException || error instanceof IllegalArgumentException)) {
            return R.string.feedback_storage_error;
        }
        if (stage == Stage.DECRYPT && (error instanceof IllegalArgumentException || error instanceof DataFormatException)) {
            return R.string.feedback_corrupt;
        }
        return encrypting ? R.string.feedback_export_error : R.string.feedback_restore_error;
    }

    private CryptoFailure() { }
}
