package org.cryptoqr.android;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Inline result for one workflow. Only the UI thread reads or changes this state. */
final class OperationFeedback {
    private static final int EMPTY = 0, BUSY = 1, SUCCESS = 2, ERROR = 3;
    private int kind;
    private int message;
    private String location;
    private int revision;
    private TextView view;
    private AppTheme theme;

    void attach(LinearLayout parent, AppTheme theme) {
        this.theme = theme;
        Context context = parent.getContext();
        view = new TextView(context);
        view.setTextSize(13);
        view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        view.setPadding(dp(10), dp(6), dp(10), dp(6));
        view.setCompoundDrawablePadding(dp(8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(6);
        parent.addView(view, params);
        render();
    }

    boolean busy() {
        return kind == BUSY;
    }

    int start(int text) {
        revision++;
        show(BUSY, text, null);
        return revision;
    }

    void success(int text, String location) {
        revision++;
        show(SUCCESS, text, location);
    }

    void success(int ticket, int text, String path) {
        if (revision == ticket) show(SUCCESS, text, path);
    }

    void error(int ticket, int text) {
        if (revision == ticket) error(text);
    }

    void error(int text) {
        revision++;
        show(ERROR, text, null);
    }

    void interrupt() {
        if (busy()) error(R.string.feedback_interrupted);
    }

    void clear() {
        revision++;
        show(EMPTY, 0, null);
    }

    void save(Bundle state, String key) {
        if (kind == EMPTY) return;
        Bundle value = new Bundle();
        // The worker belongs to this Activity and is canceled when it stops.
        value.putInt("kind", busy() ? ERROR : kind);
        value.putInt("message", busy() ? R.string.feedback_interrupted : message);
        value.putString("location", location);
        state.putBundle(key, value);
    }

    void restore(Bundle state, String key) {
        Bundle value = state.getBundle(key);
        if (value != null) {
            show(value.getInt("kind"), value.getInt("message"), value.getString("location"));
        }
    }

    private void show(int kind, int message, String location) {
        this.kind = kind;
        this.message = message;
        this.location = location;
        render();
    }

    private void render() {
        if (view == null) return;
        if (kind == EMPTY) {
            view.setText("");
            view.setVisibility(View.GONE);
            return;
        }
        int ink = theme.text, background = theme.surface, dotColor = theme.accent;
        if (kind == SUCCESS) {
            ink = theme.onMint;
            background = theme.mint;
            dotColor = theme.dark ? 0xff81e3a8 : 0xff237449;
        } else if (kind == ERROR) {
            ink = theme.dark ? 0xffffdad8 : 0xff681e23;
            background = theme.dark ? 0xff46292e : 0xffffe8e7;
            dotColor = theme.dark ? 0xffffb3ae : 0xffa02e33;
        }
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius(dp(12));
        box.setColor(background);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(dotColor);
        dot.setBounds(0, 0, dp(9), dp(9));
        view.setBackground(box);
        view.setCompoundDrawablesRelative(dot, null, null, null);
        view.setTextColor(ink);
        view.setVisibility(View.VISIBLE);
        view.setText(location == null ? view.getResources().getString(message)
                : view.getResources().getString(message, location));
    }

    private int dp(int value) {
        return Math.round(view.getResources().getDisplayMetrics().density * value);
    }
}
