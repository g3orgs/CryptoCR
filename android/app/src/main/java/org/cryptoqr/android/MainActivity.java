package org.cryptoqr.android;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** First milestone: file import and exact CQR1 page-count preview. */
public final class MainActivity extends Activity {
    private static final int PICK_FILE = 1;
    private static final int[] CODES_PER_PAGE = {6, 8, 10, 12};
    private static final String[] RESERVE_LABELS = {"Keine", "Normal", "Hoch"};

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Spinner density;
    private Spinner reserve;
    private TextView pages;
    private TextView state;
    private Long compressedBytes;
    private long loadGeneration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(28), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("CryptoQR");
        title.setTextSize(28);
        content.addView(title);

        TextView intro = new TextView(this);
        intro.setText("Datei lokal laden und die benötigten Druckseiten berechnen.");
        intro.setTextSize(16);
        addWithTopMargin(content, intro, 12);

        Button choose = new Button(this);
        choose.setText("Textdatei auswählen");
        choose.setOnClickListener(v -> pickFile());
        addWithTopMargin(content, choose, 22);

        state = new TextView(this);
        state.setText("Noch keine Datei gewählt");
        addWithTopMargin(content, state, 8);

        TextView densityLabel = new TextView(this);
        densityLabel.setText("QR-Codes pro A4-Seite");
        addWithTopMargin(content, densityLabel, 24);

        density = new Spinner(this);
        density.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"6", "8", "10", "12"}));
        density.setSelection(1);
        content.addView(density);

        TextView reserveLabel = new TextView(this);
        reserveLabel.setText("Ausfallschutz");
        addWithTopMargin(content, reserveLabel, 18);

        reserve = new Spinner(this);
        reserve.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, RESERVE_LABELS));
        reserve.setSelection(1);
        content.addView(reserve);

        pages = new TextView(this);
        pages.setText("– Seiten");
        pages.setTextSize(34);
        pages.setGravity(Gravity.CENTER_HORIZONTAL);
        addWithTopMargin(content, pages, 32);

        density.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));
        reserve.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
    }

    private void pickFile() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(pick, PICK_FILE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FILE || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        long generation = ++loadGeneration;
        compressedBytes = null;
        pages.setText("– Seiten");
        state.setText("Datei wird lokal geprüft …");
        worker.execute(() -> {
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IllegalStateException("Datei nicht lesbar");
                long size = CompressionSizer.count(input);
                runOnUiThread(() -> {
                    if (generation != loadGeneration) return;
                    compressedBytes = size;
                    state.setText("Datei gewählt");
                    updatePages();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (generation != loadGeneration) return;
                    state.setText("Datei konnte nicht gelesen werden");
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void updatePages() {
        if (compressedBytes == null || density == null || reserve == null) return;
        try {
            int codeCount = CODES_PER_PAGE[density.getSelectedItemPosition()];
            int reserveCount = reserve.getSelectedItemPosition();
            long count = PageEstimator.pages(compressedBytes, codeCount, reserveCount);
            pages.setText(count == 1 ? "1 Seite" : count + " Seiten");
        } catch (ArithmeticException | IndexOutOfBoundsException | IllegalArgumentException error) {
            pages.setText("Datei zu groß");
        }
    }

    private void addWithTopMargin(LinearLayout parent, View child, int marginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(marginDp);
        parent.addView(child, params);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
