package org.cryptoqr.android;

import org.cryptoqr.core.CqrArchive;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.security.InvalidAlgorithmParameterException;
import java.security.NoSuchAlgorithmException;
import javax.crypto.AEADBadTagException;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "de")
public class OperationFeedbackTest {
    private Context context;
    private LinearLayout container;
    private OperationFeedback feedback;
    private TextView panel;

    @Before public void attachPanel() {
        context = RuntimeEnvironment.getApplication();
        container = new LinearLayout(context);
        feedback = new OperationFeedback();
        feedback.attach(container, AppTheme.current(context));
        panel = (TextView) container.getChildAt(0);
    }

    @Test public void exportSuccessShowsLocationPasswordReminderAndGreenIndicator() {
        assertEquals(View.GONE, panel.getVisibility());
        int ticket = feedback.start(R.string.feedback_encrypting);
        assertEquals(context.getString(R.string.feedback_encrypting), panel.getText().toString());
        String path = "Interner Speicher/Download/Test/CryptoQR-CQR2 (1).pdf";
        feedback.success(ticket, R.string.feedback_encrypted, path);
        assertFalse(feedback.busy());
        assertTrue(panel.getText().toString().contains(path));
        assertTrue(panel.getText().toString().contains("Kennwort"));
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, panel.getAccessibilityLiveRegion());
        int color = dotColor();
        assertTrue(Color.green(color) > Color.red(color));

        Bundle saved = new Bundle();
        feedback.save(saved, "export");
        OperationFeedback recreated = new OperationFeedback();
        recreated.restore(saved, "export");
        recreated.attach(container, AppTheme.current(context));
        assertEquals(panel.getText().toString(), ((TextView) container.getChildAt(1)).getText().toString());
    }

    @Test public void failedAuthenticationReplacesPreviousSuccessAndIgnoresLateCallback() {
        int first = feedback.start(R.string.feedback_decrypting);
        feedback.success(first, R.string.feedback_decrypted, "previous/file.txt");
        int retry = feedback.start(R.string.feedback_decrypting);
        Exception badTag = new CqrArchive.AuthenticationException(new AEADBadTagException());
        int reason = CryptoFailure.message(badTag, CryptoFailure.Stage.DECRYPT, false);
        assertEquals(R.string.feedback_auth_error, reason);
        feedback.error(retry, reason);
        feedback.success(first, R.string.feedback_decrypted, "old/path");
        feedback.success(retry, R.string.feedback_decrypted, "late/path");
        assertEquals(context.getString(R.string.feedback_auth_error), panel.getText().toString());
        assertTrue(Color.red(dotColor()) > Color.green(dotColor()));
        feedback.clear();
        assertEquals(View.GONE, panel.getVisibility());
    }

    @Test public void interruptedWriteDoesNotDisplayLateCompletion() {
        int ticket = feedback.start(R.string.feedback_encrypting);
        feedback.interrupt();
        feedback.success(ticket, R.string.feedback_encrypted, "late.pdf");
        assertEquals(context.getString(R.string.feedback_interrupted), panel.getText().toString());
        assertFalse(feedback.busy());
    }

    @Test public void identifiesStorageFormatAndProviderFailuresWithoutLeakingMessages() {
        Exception denied = new IOException(new SecurityException("private file name"));
        assertEquals(R.string.feedback_no_write_access,
                CryptoFailure.message(denied, CryptoFailure.Stage.WRITE, false));
        assertEquals(R.string.feedback_input_error,
                CryptoFailure.message(denied, CryptoFailure.Stage.READ, true));
        assertEquals(R.string.feedback_storage_error, CryptoFailure.message(
                new IOException("private path"), CryptoFailure.Stage.WRITE, true));
        assertEquals(R.string.feedback_unsupported, CryptoFailure.message(
                new CqrArchive.UnsupportedFormatException("header"), CryptoFailure.Stage.DECRYPT, false));
        assertEquals(R.string.feedback_corrupt, CryptoFailure.message(
                new IllegalArgumentException(), CryptoFailure.Stage.DECRYPT, false));
        assertEquals(R.string.feedback_crypto_unavailable, CryptoFailure.message(
                new NoSuchAlgorithmException(), CryptoFailure.Stage.ENCRYPT, true));
        assertEquals(R.string.feedback_crypto_parameters, CryptoFailure.message(
                new InvalidAlgorithmParameterException(), CryptoFailure.Stage.DECRYPT, false));
    }

    private int dotColor() {
        GradientDrawable dot = (GradientDrawable) panel.getCompoundDrawablesRelative()[0];
        return dot.getColor().getDefaultColor();
    }
}
