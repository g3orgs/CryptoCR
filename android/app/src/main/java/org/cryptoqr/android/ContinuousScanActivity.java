package org.cryptoqr.android;

import org.cryptoqr.core.CqrCollector;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.journeyapps.barcodescanner.BarcodeCallback;
import com.journeyapps.barcodescanner.BarcodeResult;
import com.journeyapps.barcodescanner.CameraPreview;
import com.journeyapps.barcodescanner.DecoratedBarcodeView;
import com.journeyapps.barcodescanner.DefaultDecoderFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;

/** Keeps the camera open while collecting distinct CryptoQR frames. */
public final class ContinuousScanActivity extends Activity {
    static final String EXTRA_FRAMES = "org.cryptoqr.android.SCANNED_FRAMES";
    static final String EXTRA_KNOWN_KEYS = "org.cryptoqr.android.KNOWN_KEYS";
    private static final int MAX_SESSION_CODES = 400;

    private final LinkedHashSet<String> frames = new LinkedHashSet<>();
    private final LinkedHashSet<String> knownKeys = new LinkedHashSet<>();
    private final CqrCollector collector = new CqrCollector();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private DecoratedBarcodeView scanner;
    private AppTheme theme;
    private TextView count;
    private TextView feedback;
    private String lastFeedbackCode;
    private long lastFeedbackAt;
    private boolean returning;
    private Runnable removeSystemBack;
    private final Runnable clearFeedback = () -> feedback.setVisibility(View.INVISIBLE);

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.attach(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppTheme.apply(this);
        super.onCreate(savedInstanceState);
        theme = AppTheme.current(this);
        CrashRecorder.install(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        AppChrome.configureWindow(getWindow(), !theme.dark);
        removeSystemBack = AppChrome.handleSystemBack(this, this::returnFrames);
        if (savedInstanceState != null) {
            ArrayList<String> old = savedInstanceState.getStringArrayList(EXTRA_FRAMES);
            if (old != null) frames.addAll(old);
            ArrayList<String> known = savedInstanceState.getStringArrayList(EXTRA_KNOWN_KEYS);
            if (known != null) knownKeys.addAll(known);
            for (String frame : frames) {
                if (frame.startsWith("CQR1") || frame.startsWith("CQR2")) {
                    try { collector.add(frame); } catch (Exception ignored) { }
                }
            }
        } else {
            ArrayList<String> known = getIntent().getStringArrayListExtra(EXTRA_KNOWN_KEYS);
            if (known != null) knownKeys.addAll(known);
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(theme.background);
        root.setPadding(0, dp(12), 0, 0);
        AppChrome.applySafePadding(root);
        scanner = new DecoratedBarcodeView(this);
        scanner.setDecoderFactory(new DefaultDecoderFactory(
                Collections.singletonList(BarcodeFormat.QR_CODE)));
        scanner.setStatusText(getString(R.string.scan_aim));
        root.addView(scanner, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(12), dp(4), dp(12), dp(4));
        top.setBackgroundColor(theme.surface);
        top.addView(AppChrome.iconButton(this, R.drawable.ic_back, getString(R.string.back), this::returnFrames),
                dp(48), dp(48));
        count = new TextView(this);
        count.setPaddingRelative(dp(12), 0, dp(6), 0);
        count.setTextColor(theme.text);
        count.setTextSize(17);
        count.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        updateCount();
        top.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        Button finish = new Button(this);
        finish.setText(getString(R.string.scan_done));
        finish.setAllCaps(false);
        finish.setTextColor(theme.onAccent);
        finish.setBackground(rounded(theme.accent));
        finish.setOnClickListener(v -> returnFrames());
        top.addView(finish);
        FrameLayout.LayoutParams topPosition = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        root.addView(top, topPosition);

        feedback = new TextView(this);
        feedback.setTextSize(19);
        feedback.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        feedback.setGravity(Gravity.CENTER);
        feedback.setPadding(dp(20), dp(14), dp(20), dp(14));
        feedback.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams messagePosition = new FrameLayout.LayoutParams(
                -2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        messagePosition.bottomMargin = dp(90);
        root.addView(feedback, messagePosition);
        setContentView(root);

        scanner.getBarcodeView().addStateListener(new CameraPreview.StateListener() {
            @Override public void previewSized() { }
            @Override public void previewStarted() { }
            @Override public void previewStopped() { }
            @Override public void cameraClosed() { }
            @Override public void cameraError(Exception error) {
                runOnUiThread(() -> showFeedback(getString(R.string.camera_unavailable), false));
            }
        });
        scanner.decodeContinuous(new BarcodeCallback() {
            @Override public void barcodeResult(BarcodeResult result) {
                runOnUiThread(() -> accept(result.getText()));
            }
        });
    }

    private void accept(String value) {
        if (returning) return;
        if (value == null || value.length() != 694
                || !(value.startsWith("CQR2") || value.startsWith("CQR1")
                || value.startsWith("CQD1"))) return;
        String key = value.substring(0, 43);
        if (frames.size() >= MAX_SESSION_CODES && !knownKeys.contains(key)) {
            showFeedback(getString(R.string.scan_limit), false);
            return;
        }
        boolean added = knownKeys.add(key);
        if (added) frames.add(value);
        long now = SystemClock.elapsedRealtime();
        if (added) {
            updateCount();
            showFeedback(getString(R.string.scan_accepted), true);
            if (value.startsWith("CQR1") || value.startsWith("CQR2")) {
                try {
                    if (collector.add(value) != null) {
                        returnFrames();
                        return;
                    }
                } catch (Exception ignored) {
                    // MainActivity reports malformed or unrelated frames after the session.
                }
            }
        } else if (!value.equals(lastFeedbackCode) || now - lastFeedbackAt > 1500) {
            showFeedback(getString(R.string.scan_duplicate), false);
        } else {
            return;
        }
        lastFeedbackCode = value;
        lastFeedbackAt = now;
    }

    private void updateCount() {
        count.setText(getResources().getQuantityString(R.plurals.new_codes, frames.size(), frames.size()));
    }

    private void showFeedback(String message, boolean fresh) {
        feedback.setText(message);
        feedback.setTextColor(fresh ? theme.onMint : theme.onAccent);
        feedback.setBackground(rounded(fresh ? theme.mint : theme.accent));
        feedback.setVisibility(View.VISIBLE);
        handler.removeCallbacks(clearFeedback);
        handler.postDelayed(clearFeedback, 1050);
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(18));
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void returnFrames() {
        if (returning) return;
        returning = true;
        Intent result = new Intent();
        result.putStringArrayListExtra(EXTRA_FRAMES, new ArrayList<>(frames));
        setResult(RESULT_OK, result);
        finish();
    }

    @Override protected void onResume() {
        super.onResume();
        try {
            scanner.resume();
        } catch (RuntimeException error) {
            showFeedback(getString(R.string.camera_unavailable), false);
        }
    }

    @Override protected void onPause() {
        scanner.pause();
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putStringArrayList(EXTRA_FRAMES, new ArrayList<>(frames));
        state.putStringArrayList(EXTRA_KNOWN_KEYS, new ArrayList<>(knownKeys));
        super.onSaveInstanceState(state);
    }

    @Override public void onBackPressed() {
        returnFrames();
    }

    @Override protected void onDestroy() {
        if (removeSystemBack != null) removeSystemBack.run();
        handler.removeCallbacks(clearFeedback);
        super.onDestroy();
    }
}
