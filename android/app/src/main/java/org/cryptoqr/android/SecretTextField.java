package org.cryptoqr.android;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.EditText;

/** Mark selections copied via the system text menu as sensitive, too. */
public final class SecretTextField extends EditText {
    public SecretTextField(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override public boolean onTextContextMenuItem(int id) {
        if (id != android.R.id.copy && id != android.R.id.cut) return super.onTextContextMenuItem(id);
        int start = Math.min(getSelectionStart(), getSelectionEnd());
        int end = Math.max(getSelectionStart(), getSelectionEnd());
        if (start < 0 || start == end) return false;
        TextWindow.copy(getContext(), getText().subSequence(start, end));
        if (id == android.R.id.cut) getText().delete(start, end);
        else setSelection(end);
        return true;
    }
}
