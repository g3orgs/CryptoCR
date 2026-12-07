package org.cryptoqr.android;

import org.cryptoqr.core.CqrArchive;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.icu.text.Normalizer2;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.nio.CharBuffer;
import java.util.function.Consumer;

final class PasswordPrompt {
    private final Activity activity;
    private final EditText first;
    private final EditText repeated;
    private final AlertDialog dialog;

    PasswordPrompt(Activity activity, String title, boolean confirm,
                   Consumer<CqrArchive.Password> accepted, Consumer<PasswordPrompt> dismissed) {
        this.activity = activity;
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(12), dp(20), 0);
        first = addField(form, false);
        repeated = confirm ? addField(form, true) : null;
        TextView review = new TextView(activity);
        review.setId(R.id.password_review_hint);
        review.setText(R.string.password_review);
        review.setTextColor(AppTheme.current(activity).accent);
        review.setPadding(0, dp(6), 0, 0);
        review.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        review.setVisibility(View.GONE);
        form.addView(review);
        TextWatcher watcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            public void afterTextChanged(Editable value) {}
            public void onTextChanged(CharSequence value, int start, int before, int count) {
                boolean visible = needsReview(first.getText())
                        || (repeated != null && needsReview(repeated.getText()));
                review.setVisibility(visible ? View.VISIBLE : View.GONE);
            }
        };
        first.addTextChangedListener(watcher);
        if (repeated != null) repeated.addTextChangedListener(watcher);
        if (confirm) {
            TextView guidance = new TextView(activity);
            guidance.setText(R.string.password_guidance);
            guidance.setTextColor(AppTheme.current(activity).muted);
            guidance.setPadding(0, dp(6), 0, 0);
            form.addView(guidance);
        }
        ScrollView viewport = new ScrollView(activity);
        viewport.addView(form);
        dialog = new AlertDialog.Builder(activity).setTitle(title).setView(viewport)
                .setNegativeButton(R.string.password_cancel, (d, button) -> dismiss())
                .setPositiveButton(R.string.password_continue, null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> submit(accepted)));
        dialog.setOnCancelListener(ignored -> clearFields());
        dialog.setOnDismissListener(ignored -> {
            clearFields();
            dismissed.accept(this);
        });
    }

    void show() { dialog.show(); }

    void dismiss() {
        clearFields();
        dialog.dismiss();
    }

    private static boolean needsReview(CharSequence text) {
        int length = text.length();
        if (length == 0) return false;
        if (isSpace(Character.codePointAt(text, 0)) || isSpace(Character.codePointBefore(text, length))) {
            return true;
        }
        int symbols = 0;
        for (int i = 0; i < length;) {
            int codePoint = Character.codePointAt(text, i);
            // These consecutive Unicode categories cover all punctuation and symbols.
            int type = Character.getType(codePoint);
            if (type >= Character.DASH_PUNCTUATION && type <= Character.FINAL_QUOTE_PUNCTUATION
                    && ++symbols >= 3) return true;
            i += Character.charCount(codePoint);
        }
        return false;
    }

    private static boolean isSpace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }

    private EditText addField(LinearLayout form, boolean confirmation) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        EditText field = (EditText) activity.getLayoutInflater().inflate(R.layout.password_input, row, false);
        if (confirmation) field.setId(R.id.password_repeat_field);
        field.setHint(confirmation ? R.string.password_repeat : R.string.password_entry);
        if (Build.VERSION.SDK_INT >= 29) field.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        row.addView(field);
        int show = confirmation ? R.string.password_repeat_show : R.string.password_show;
        int hide = confirmation ? R.string.password_repeat_hide : R.string.password_hide;
        ImageButton eye = new ImageButton(activity, null, android.R.attr.borderlessButtonStyle);
        eye.setImageResource(R.drawable.ic_visibility);
        eye.setImageTintList(ColorStateList.valueOf(AppTheme.current(activity).accent));
        eye.setContentDescription(activity.getString(show));
        eye.setTooltipText(activity.getString(show));
        eye.setOnClickListener(v -> {
            boolean reveal = field.getTransformationMethod() != null;
            int start = field.getSelectionStart(), end = field.getSelectionEnd();
            field.setTransformationMethod(reveal ? null : PasswordTransformationMethod.getInstance());
            if (start >= 0 && end >= 0) field.setSelection(start, end);
            String description = activity.getString(reveal ? hide : show);
            eye.setImageResource(reveal ? R.drawable.ic_visibility_off : R.drawable.ic_visibility);
            eye.setContentDescription(description);
            eye.setTooltipText(description);
        });
        row.addView(eye, dp(48), dp(48));
        form.addView(row);
        return field;
    }

    private void submit(Consumer<CqrArchive.Password> accepted) {
        Editable entered = first.getText();
        if (entered.length() == 0) {
            first.setError(activity.getString(R.string.password_missing));
            first.requestFocus();
            return;
        }
        if (repeated != null && !TextUtils.equals(entered, repeated.getText())) {
            repeated.setError(activity.getString(R.string.password_mismatch));
            repeated.requestFocus();
            return;
        }
        StringBuilder normalized = new StringBuilder(entered.length());
        CqrArchive.Password password = null;
        try {
            Normalizer2.getNFCInstance().normalize(entered, normalized);
            password = CqrArchive.Password.fromNormalized(normalized);
            dismiss();
            accepted.accept(password);
            password = null; // Ownership passed to the worker.
        } finally {
            if (password != null) password.cancel();
            for (int i = 0; i < normalized.length(); i++) normalized.setCharAt(i, '\0');
            normalized.setLength(0);
            clearFields();
        }
    }

    private void clearFields() {
        clear(first);
        if (repeated != null) clear(repeated);
    }

    private static void clear(EditText field) {
        Editable text = field.getText();
        if (text.length() == 0) return;
        text.replace(0, text.length(), CharBuffer.allocate(text.length()));
        text.clear();
    }

    private int dp(int size) {
        return Math.round(size * activity.getResources().getDisplayMetrics().density);
    }
}
