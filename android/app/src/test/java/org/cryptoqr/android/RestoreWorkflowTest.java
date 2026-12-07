package org.cryptoqr.android;

import org.cryptoqr.core.CqrArchive;
import org.cryptoqr.core.CqrFrames;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity.IntentForResult;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowContentResolver;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "de-rDE-w360dp-h640dp-mdpi")
public class RestoreWorkflowTest {
    private static final String AUTHORITY = "org.cryptoqr.test.documents";
    private static final Uri TREE = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "vault");
    private static final String FILE = "source.txt";

    /** SAF provider that renames restored documents and can fail a stream close after writing. */
    private static final class TestDocuments extends ContentProvider {
        final Map<String, ByteArrayOutputStream> files = new ConcurrentHashMap<>();
        boolean failClose;
        int restoreCreates;

        @Override public boolean onCreate() { return true; }

        // ShadowContentResolver dispatches the legacy query overload directly.
        @Override public Cursor query(Uri uri, String[] projection, String sel, String[] args, String order) {
            MatrixCursor cursor = new MatrixCursor(projection);
            if ("children".equals(uri.getLastPathSegment())) {
                for (String id : files.keySet()) cursor.addRow(new Object[]{id});
            } else {
                String id = DocumentsContract.getDocumentId(uri);
                cursor.addRow(new Object[]{"vault".equals(id) ? "Testordner" : id});
            }
            return cursor;
        }

        @Override public Bundle call(String method, String arg, Bundle extras) {
            Uri document = extras.getParcelable("uri");
            String id = DocumentsContract.getDocumentId(document);
            Bundle result = new Bundle();
            if ("android:createDocument".equals(method)) {
                String created = createDocument(id, extras.getString(DocumentsContract.Document.COLUMN_MIME_TYPE),
                        extras.getString(DocumentsContract.Document.COLUMN_DISPLAY_NAME));
                result.putParcelable("uri", DocumentsContract.buildDocumentUriUsingTree(TREE, created));
            } else if ("android:deleteDocument".equals(method)) {
                files.remove(id);
            } else {
                return super.call(method, arg, extras);
            }
            return result;
        }

        private String createDocument(String parent, String mime, String requested) {
            boolean restore = FILE.equals(requested);
            String actual = restore ? "provider-" + (++restoreCreates) + ".txt" : requested;
            boolean fail = restore && failClose;
            ByteArrayOutputStream stream = new ByteArrayOutputStream() {
                @Override public void close() throws IOException {
                    if (fail) throw new IOException("private provider details");
                    super.close();
                }
            };
            files.put(actual, stream);
            Uri document = DocumentsContract.buildDocumentUriUsingTree(TREE, actual);
            shadowOf(getContext().getContentResolver()).registerOutputStreamSupplier(document, () -> {
                stream.reset();
                return stream;
            });
            return actual;
        }

        @Override public String getType(Uri uri) { return "text/plain"; }
        @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
        @Override public int update(Uri uri, ContentValues values, String sel, String[] args) {
            throw new UnsupportedOperationException();
        }
        @Override public int delete(Uri uri, String sel, String[] args) { throw new UnsupportedOperationException(); }
    }

    @Test public void actualRestoreReportsAuthenticationWriteFailureAndFinalProviderName() throws Exception {
        byte[] expected = "QR restore integration test".getBytes(StandardCharsets.UTF_8);
        String password = "ö correct password";
        byte[] archive = CqrArchive.encryptNamed(expected, FILE, password.toCharArray());

        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = controller.get();
        TestDocuments provider = new TestDocuments();
        ProviderInfo info = new ProviderInfo();
        info.authority = AUTHORITY;
        info.exported = true;
        info.grantUriPermissions = true;
        info.readPermission = info.writePermission = Manifest.permission.MANAGE_DOCUMENTS;
        provider.attachInfo(activity, info);
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider);

        tap(activity, R.string.settings);
        tap(activity, R.string.folder_choose);
        IntentForResult folder = shadowOf(activity).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, folder.intent.getAction());
        activity.onActivityResult(folder.requestCode, Activity.RESULT_OK, new Intent().setData(TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        assertEquals(DiagnosticLog.read(), TREE, OutputFolder.selected(activity));
        tap(activity, R.string.back);
        tap(activity, R.string.decrypt);

        String confirmed = "AES-GCM-Prüfwert bestätigt";
        byte[] damagedTag = archive.clone();
        damagedTag[damagedTag.length - 1] ^= 1;
        importArchive(activity, damagedTag);
        assertNoTextContaining(activity, confirmed);
        submit(password);
        awaitText(activity, activity.getString(R.string.feedback_auth_error));
        assertNoTextContaining(activity, confirmed);
        assertEquals(0, provider.restoreCreates);

        importArchive(activity, archive);
        submit("wrong");
        awaitText(activity, activity.getString(R.string.feedback_auth_error));
        assertNoTextContaining(activity, confirmed);
        assertEquals(0, provider.restoreCreates);

        provider.failClose = true;
        tap(activity, R.string.unlock_button);
        submit(password);
        awaitText(activity, activity.getString(R.string.feedback_storage_error));
        assertNoTextContaining(activity, confirmed);
        assertEquals(1, provider.restoreCreates);
        assertFalse("partial document removed", provider.files.containsKey("provider-1.txt"));

        provider.failClose = false;
        tap(activity, R.string.unlock_button);
        submit(password);
        String displayed = activity.getString(R.string.feedback_decrypted, "Testordner/provider-2.txt");
        awaitText(activity, displayed);
        assertTrue(displayed.contains(confirmed));
        assertArrayEquals(expected, provider.files.get("provider-2.txt").toByteArray());
        controller.recreate();
        awaitText(controller.get(), displayed);
        controller.pause().stop().destroy();
    }

    @Test public void pastedTextOpensWithoutFolderAndExportsOnlyOnRequest() throws Exception {
        String expected = "  Erste Zeile 🌅\r\nZweite Zeile\n";
        String password = "test-pass";
        byte[] archive;
        try (CqrArchive.Password secret = CqrArchive.Password.fromNormalized(password)) {
            archive = CqrArchive.encryptText(expected.getBytes(StandardCharsets.UTF_8), secret);
        }
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = controller.get();
        tap(activity, R.string.encrypt);
        tap(activity, R.string.text_input);
        AlertDialog editor = ShadowAlertDialog.getLatestAlertDialog();
        EditText field = editor.findViewById(R.id.text_editor);
        shadowOf(Looper.getMainLooper()).idle();
        field.setText(expected);
        editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertTrue(find(activity, activity.getString(R.string.export_button)).isEnabled());
        tap(activity, R.string.text_input);
        editor = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(expected, ((EditText) editor.findViewById(R.id.text_editor)).getText().toString());
        editor.cancel();
        tap(activity, R.string.back);
        tap(activity, R.string.decrypt);
        importArchive(activity, archive);
        submit(password);
        awaitText(activity, activity.getString(R.string.text_verified));
        AlertDialog result = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(result.isShowing());
        assertNull(shadowOf(activity).getNextStartedActivityForResult());
        assertEquals(expected, ((EditText) result.findViewById(R.id.text_editor)).getText().toString());
        String edited = expected + "Export vom Editor";
        ((EditText) result.findViewById(R.id.text_editor)).append("Export vom Editor");
        shadowOf(Looper.getMainLooper()).idle();
        result.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        assertEquals(edited, activity.getSystemService(android.content.ClipboardManager.class)
                .getPrimaryClip().getItemAt(0).getText().toString());
        result.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        IntentForResult folder = shadowOf(activity).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, folder.intent.getAction());

        TestDocuments provider = new TestDocuments();
        ProviderInfo info = new ProviderInfo();
        info.authority = AUTHORITY;
        info.exported = true;
        info.grantUriPermissions = true;
        info.readPermission = info.writePermission = Manifest.permission.MANAGE_DOCUMENTS;
        provider.attachInfo(activity, info);
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider);
        activity.onActivityResult(folder.requestCode, Activity.RESULT_OK, new Intent().setData(TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        awaitText(activity, activity.getString(R.string.text_exported, "Testordner/CryptoQR.txt"));
        assertArrayEquals(edited.getBytes(StandardCharsets.UTF_8), provider.files.get("CryptoQR.txt").toByteArray());
        controller.pause().stop().destroy();
    }

    private static void importArchive(MainActivity activity, byte[] archive) throws Exception {
        byte[] frames = String.join("\n", CqrFrames.fromArchive(archive, 1)).getBytes(StandardCharsets.US_ASCII);
        Uri source = Uri.parse("content://org.cryptoqr.test.input/frames.txt");
        shadowOf(activity.getContentResolver()).registerInputStreamSupplier(source,
                () -> new ByteArrayInputStream(frames));
        tap(activity, R.string.choose_qr);
        IntentForResult picker = shadowOf(activity).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.getAction());
        activity.onActivityResult(picker.requestCode, Activity.RESULT_OK, new Intent().setData(source));
        await(() -> currentPrompt() != null, "automatic password prompt");
    }

    private static void assertNoTextContaining(MainActivity activity, String text) {
        ArrayList<View> matches = new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(matches, text, View.FIND_VIEWS_WITH_TEXT);
        assertTrue("Unexpected verification message", matches.isEmpty());
    }

    private static AlertDialog currentPrompt() {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        return dialog != null && dialog.isShowing() && dialog.findViewById(R.id.password_field) != null
                ? dialog : null;
    }

    private static void submit(String password) {
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog dialog = currentPrompt();
        assertNotNull(dialog);
        ((EditText) dialog.findViewById(R.id.password_field)).setText(password);
        assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
    }

    private static View find(MainActivity activity, String text) {
        ArrayList<View> views = new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(views, text,
                View.FIND_VIEWS_WITH_TEXT | View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        for (View view : views) {
            if (text.contentEquals(String.valueOf(view.getContentDescription()))
                    || view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        }
        return null;
    }

    private static void tap(MainActivity activity, int label) {
        View target = find(activity, activity.getString(label));
        assertNotNull(activity.getString(label), target);
        while (!target.isClickable()) target = (View) target.getParent();
        assertTrue(target.performClick());
    }

    private static void awaitText(MainActivity activity, String message) throws InterruptedException {
        await(() -> find(activity, message) != null, message);
    }

    private static void await(BooleanSupplier done, String description) throws InterruptedException {
        long deadline = System.nanoTime() + 20_000_000_000L;
        while (!done.getAsBoolean() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(12);
        }
        assertTrue(description, done.getAsBoolean());
    }
}
