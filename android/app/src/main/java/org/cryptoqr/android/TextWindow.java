package org.cryptoqr.android;

import org.cryptoqr.core.CqrArchive;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Build;
import android.os.PersistableBundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

final class TextWindow {
    private TextWindow() {}

    static AlertDialog edit(Activity activity, String draft, Consumer<String> accept) {
        EditText field = (EditText) activity.getLayoutInflater().inflate(R.layout.text_editor, null);
        field.setText(draft);
        field.setSelection(field.length());
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.text_input).setView(field)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.text_use, null).create();
        protect(dialog, field);
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String value = field.getText().toString();
                    if (value.isEmpty()) {
                        field.setError(activity.getString(R.string.text_empty));
                    } else if (value.length() > CqrArchive.MAX_INPUT
                            || value.getBytes(StandardCharsets.UTF_8).length > CqrArchive.MAX_INPUT) {
                        field.setError(activity.getString(R.string.feedback_input_limit));
                    } else {
                        accept.accept(value);
                        dialog.dismiss();
                    }
                }));
        dialog.show();
        return dialog;
    }

    static AlertDialog result(Activity activity, String value, Consumer<String> export) {
        EditText text = (EditText) activity.getLayoutInflater().inflate(R.layout.text_editor, null);
        text.setText(value);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(R.string.text_result)
                .setView(text).setNegativeButton(R.string.close, null)
                .setNeutralButton(R.string.text_copy, null)
                .setPositiveButton(R.string.text_export, (d, w) -> export.accept(text.getText().toString())).create();
        protect(dialog, text);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            copy(activity, text.getText().toString());
            if (Build.VERSION.SDK_INT < 33)
                Toast.makeText(activity, R.string.text_copied, Toast.LENGTH_SHORT).show();
        }));
        dialog.show();
        return dialog;
    }

    static void copy(android.content.Context context, CharSequence value) {
        ClipData clip = ClipData.newPlainText("CryptoQR", value.toString());
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
        clip.getDescription().setExtras(extras);
        context.getSystemService(ClipboardManager.class).setPrimaryClip(clip);
    }

    private static void protect(AlertDialog dialog, View field) {
        field.setSaveEnabled(false);
        if (Build.VERSION.SDK_INT >= 29) field.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
}
