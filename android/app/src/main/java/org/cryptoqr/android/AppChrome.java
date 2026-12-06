package org.cryptoqr.android;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.ImageButton;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

final class AppChrome {
    private AppChrome() {}

    static void configureWindow(Window window, boolean light) {
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (light) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(flags);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
    }

    /** Keep the view's own padding in addition to the system bars and camera cutout. */
    static void applySafePadding(View root) {
        int left = root.getPaddingLeft(), top = root.getPaddingTop();
        int right = root.getPaddingRight(), bottom = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsetsIgnoringVisibility(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(left + bars.left, top + bars.top, right + bars.right,
                        bottom + bars.bottom);
            } else {
                int l = insets.getSystemWindowInsetLeft(), t = insets.getSystemWindowInsetTop();
                int r = insets.getSystemWindowInsetRight(), b = insets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= 28) {
                    DisplayCutout cutout = insets.getDisplayCutout();
                    if (cutout != null) {
                        l = Math.max(l, cutout.getSafeInsetLeft());
                        t = Math.max(t, cutout.getSafeInsetTop());
                        r = Math.max(r, cutout.getSafeInsetRight());
                        b = Math.max(b, cutout.getSafeInsetBottom());
                    }
                }
                view.setPadding(left + l, top + t, right + r, bottom + b);
            }
            return insets;
        });
        root.requestApplyInsets();
    }

    static ImageButton iconButton(Context context, int icon, String name, Runnable action) {
        AppTheme theme = AppTheme.current(context);
        ImageButton button = new ImageButton(context);
        GradientDrawable background = new GradientDrawable();
        background.setColor(theme.lavender);
        background.setShape(GradientDrawable.OVAL);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf((theme.accent & 0x00FFFFFF) | 0x38000000), background, null));
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(theme.accent));
        button.setContentDescription(name);
        button.setTooltipText(name);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    /** Before Android 13 the Activity's onBackPressed handles the system Back button. */
    static Runnable handleSystemBack(Activity activity, Runnable action) {
        if (Build.VERSION.SDK_INT < 33) return null;
        OnBackInvokedDispatcher dispatcher = activity.getOnBackInvokedDispatcher();
        OnBackInvokedCallback callback = action::run;
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
        return () -> dispatcher.unregisterOnBackInvokedCallback(callback);
    }
}
