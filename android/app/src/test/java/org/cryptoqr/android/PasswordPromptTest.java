package org.cryptoqr.android;

import org.cryptoqr.core.CqrArchive;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "de-rDE")
public class PasswordPromptTest {
    @Test public void eachEyePreservesSelectionAndCancellationClearsBothFields() {
        AlertDialog dialog = open(password -> fail("Cancelled input was submitted"));
        EditText first = dialog.findViewById(R.id.password_field);
        EditText repeated = dialog.findViewById(R.id.password_repeat_field);
        first.setText("test!$");
        repeated.setText("test!$");
        first.setSelection(1, 3);
        View eye = ((LinearLayout) first.getParent()).getChildAt(1);
        assertNotNull(first.getTransformationMethod());
        eye.performClick();
        assertNull(first.getTransformationMethod());
        assertNotNull(repeated.getTransformationMethod());
        assertEquals("Kennwort ausblenden", eye.getContentDescription());
        assertEquals(1, first.getSelectionStart());
        assertEquals(3, first.getSelectionEnd());
        eye.performClick();
        assertNotNull(first.getTransformationMethod());
        dialog.cancel();
        idle();
        assertEquals(0, first.length());
        assertEquals(0, repeated.length());
    }

    @Test public void confirmMismatchKeepsDialogOpenAndMatchingInputIsNormalized() {
        AtomicReference<CqrArchive.Password> result = new AtomicReference<>();
        AlertDialog dialog = open(result::set);
        EditText first = dialog.findViewById(R.id.password_field);
        EditText repeated = dialog.findViewById(R.id.password_repeat_field);
        first.setText("Cafe\u0301 🔒$");
        repeated.setText("another");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertTrue(dialog.isShowing());
        assertNull(result.get());
        assertNotNull(repeated.getError());
        repeated.setText("Cafe\u0301 🔒$");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals(0, first.length());
        assertEquals(0, repeated.length());
        byte[] bytes = ReflectionHelpers.getField(result.get(), "bytes");
        assertArrayEquals("Café 🔒$".getBytes(StandardCharsets.UTF_8), bytes);
        result.get().close();
        assertArrayEquals(new byte[bytes.length], bytes);
    }

    @Test public void optionalReviewHintStartsAtThreeSymbolsOrEdgeWhitespace() {
        AlertDialog dialog = open(password -> password.close());
        EditText first = dialog.findViewById(R.id.password_field);
        EditText repeated = dialog.findViewById(R.id.password_repeat_field);
        View hint = dialog.findViewById(R.id.password_review_hint);
        first.setText("abc_🔒");
        assertEquals(View.GONE, hint.getVisibility());
        first.append("€");
        assertEquals(View.VISIBLE, hint.getVisibility());
        first.setText("abc def");
        assertEquals(View.GONE, hint.getVisibility());
        repeated.setText(" abc");
        assertEquals(View.VISIBLE, hint.getVisibility());
        repeated.setText("abc\u00a0");
        assertEquals(View.VISIBLE, hint.getVisibility());
        repeated.setText("abc");
        assertEquals(View.GONE, hint.getVisibility());
        first.setText(" €!🔒 ");
        repeated.setText(" €!🔒 ");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertFalse(dialog.isShowing());
    }

    @Test public void exceptionDuringSubmissionClearsFieldsAndPasswordBytes() {
        AtomicReference<byte[]> input = new AtomicReference<>();
        AlertDialog dialog = open(password -> {
            input.set(ReflectionHelpers.getField(password, "bytes"));
            throw new IllegalStateException("simulated failure");
        });
        EditText first = dialog.findViewById(R.id.password_field);
        EditText repeated = dialog.findViewById(R.id.password_repeat_field);
        first.setText("!test!");
        repeated.setText("!test!");
        assertThrows(IllegalStateException.class, () -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        assertEquals(0, first.length());
        assertEquals(0, repeated.length());
        assertArrayEquals(new byte[input.get().length], input.get());
    }

    @Test public void backgroundAndShutdownWipeAQueuedPasswordBeforeTheWorkerRuns() throws Exception {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = controller.get();
        ExecutorService worker = ReflectionHelpers.getField(activity, "worker");
        CountDownLatch gate = new CountDownLatch(1);
        worker.execute(() -> {
            try {
                gate.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
        CqrArchive.Password password = CqrArchive.Password.fromNormalized("queued input");
        byte[] bytes = ReflectionHelpers.getField(password, "bytes");
        AtomicBoolean ran = new AtomicBoolean(false);
        Consumer<CqrArchive.Password> work = value -> ran.set(true);
        try {
            ReflectionHelpers.callInstanceMethod(activity, "runWithPassword",
                    ClassParameter.from(CqrArchive.Password.class, password),
                    ClassParameter.from(Consumer.class, work));
            controller.pause().stop();
            assertArrayEquals(new byte[bytes.length], bytes);
            controller.destroy();
            gate.countDown();
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
            assertFalse(ran.get());
        } finally {
            gate.countDown();
        }
    }

    private static AlertDialog open(Consumer<CqrArchive.Password> work) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.CryptoQR);
        PasswordPrompt prompt = new PasswordPrompt(activity, "Test", true, work, ignored -> {});
        prompt.show();
        idle();
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
