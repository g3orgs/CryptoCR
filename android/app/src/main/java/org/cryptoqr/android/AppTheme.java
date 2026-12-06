package org.cryptoqr.android;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;

final class AppTheme {
    private static final AppTheme LIGHT = new AppTheme(false, 0xFFF8F7FD, 0xFFFFFFFF,
            0xFF211E29, 0xFF686473, 0xFF5A4AA8, 0xFFFFFFFF,
            0xFFEAE4FA, 0xFFE2F2EC, 0xFF20594A);
    private static final AppTheme DARK = new AppTheme(true, 0xFF13151D, 0xFF242835,
            0xFFF1F1FA, 0xFFC1C2D1, 0xFFC1B6FF, 0xFF271C54,
            0xFF312D45, 0xFF203C39, 0xFFB6EEDE);

    final boolean dark;
    final int background, surface, text, muted, accent, onAccent, lavender, mint, onMint;

    private AppTheme(boolean dark, int background, int surface, int text, int muted,
                     int accent, int onAccent, int lavender, int mint, int onMint) {
        this.dark = dark;
        this.background = background;
        this.surface = surface;
        this.text = text;
        this.muted = muted;
        this.accent = accent;
        this.onAccent = onAccent;
        this.lavender = lavender;
        this.mint = mint;
        this.onMint = onMint;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE);
    }

    static AppTheme current(Context context) {
        int mode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return preferences(context).getBoolean("dark", mode == Configuration.UI_MODE_NIGHT_YES)
                ? DARK : LIGHT;
    }

    static AppTheme apply(Activity activity) {
        AppTheme theme = current(activity);
        activity.setTheme(theme.style());
        return theme;
    }

    AppTheme toggle(Activity activity) {
        AppTheme next = dark ? LIGHT : DARK;
        preferences(activity).edit().putBoolean("dark", next.dark).apply();
        activity.setTheme(next.style());
        // A live toggle keeps the current scan session. Reset inherited widget attributes
        // before recreating the views, including platform spinner and dialog styles.
        Resources.Theme nativeTheme = activity.getResources().newTheme();
        nativeTheme.applyStyle(next.style(), true);
        activity.getTheme().setTo(nativeTheme);
        return next;
    }

    private int style() {
        return dark ? R.style.CryptoQRDark : R.style.CryptoQRLight;
    }
}
