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

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local page preview and an unencrypted print/scan round trip. */
public final class MainActivity extends Activity {
    private static final int PICK_FILE = 1;
    private static final int CREATE_DEMO_PDF = 2;
    private static final int[] CODES_PER_PAGE = {6, 8, 10, 12};
    private static final String[] RESERVE_LABELS = {"Keine", "Normal", "Hoch"};

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Spinner density;
    private Spinner reserve;
    private TextView pages;
    private TextView state;
    private Long compressedBytes;
    private Long rawBytes;
    private long loadGeneration;
    private final DemoCollector demo = new DemoCollector();
    private TextView scanState;
    private TextView restoredText;
    private TextView demoPages;
    private Button exportDemo;
    private Uri selectedUri;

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

        TextView demoTitle = new TextView(this);
        demoTitle.setText("Druck- und Scantest (ohne Verschlüsselung)");
        demoTitle.setTextSize(20);
        addWithTopMargin(content, demoTitle, 32);

        exportDemo = new Button(this);
        exportDemo.setText("Demo-PDF aus gewählter Datei erstellen");
        exportDemo.setEnabled(false);
        exportDemo.setOnClickListener(v -> createDemoPdf());
        addWithTopMargin(content, exportDemo, 12);

        demoPages = new TextView(this);
        demoPages.setText("Demotest: noch keine Datei gewählt");
        addWithTopMargin(content, demoPages, 6);

        Button scan = new Button(this);
        scan.setText("Demo-QR-Code scannen");
        scan.setOnClickListener(v -> new IntentIntegrator(this)
                .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
                .setPrompt("Einen CQD1-Democode scannen")
                .setBeepEnabled(false)
                .initiateScan());
        addWithTopMargin(content, scan, 12);

        Button clear = new Button(this);
        clear.setText("Scanliste leeren");
        clear.setOnClickListener(v -> {
            demo.clear();
            scanState.setText("Noch kein Democode gescannt");
            restoredText.setText("");
        });
        content.addView(clear);

        scanState = new TextView(this);
        scanState.setText("Noch kein Democode gescannt");
        addWithTopMargin(content, scanState, 12);

        restoredText = new TextView(this);
        restoredText.setTextIsSelectable(true);
        addWithTopMargin(content, restoredText, 12);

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

    private void createDemoPdf() {
        if (selectedUri == null) return;
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        create.addCategory(Intent.CATEGORY_OPENABLE);
        create.setType("application/pdf");
        create.putExtra(Intent.EXTRA_TITLE, "CryptoQR-Demo.pdf");
        startActivityForResult(create, CREATE_DEMO_PDF);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CREATE_DEMO_PDF) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri target = data.getData();
                Uri source = selectedUri;
                int perPage = CODES_PER_PAGE[density.getSelectedItemPosition()];
                exportDemo.setEnabled(false);
                worker.execute(() -> {
                    try (InputStream input = getContentResolver().openInputStream(source)) {
                        if (input == null) throw new IllegalStateException("Datei nicht lesbar");
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        byte[] buffer = new byte[8192];
                        int count;
                        while ((count = input.read(buffer)) != -1) {
                            bytes.write(buffer, 0, count);
                            if (bytes.size() > 1_000_000) {
                                throw new IllegalArgumentException("Demo-Datei zu groß (maximal 1 MB)");
                            }
                        }
                        byte[] text = bytes.toByteArray();
                        if (DemoFrames.fromUtf8(text).size() > perPage * 3) {
                            throw new IllegalArgumentException("Demotest auf 3 Seiten begrenzt");
                        }
                        try (OutputStream output = getContentResolver().openOutputStream(target)) {
                            if (output == null) throw new IllegalStateException("PDF-Ziel nicht beschreibbar");
                            DemoPdfWriter.write(text, perPage, output);
                        }
                        runOnUiThread(() -> {
                            exportDemo.setEnabled(true);
                            Toast.makeText(this, "Demo-PDF gespeichert", Toast.LENGTH_LONG).show();
                        });
                    } catch (Exception error) {
                        runOnUiThread(() -> {
                            exportDemo.setEnabled(true);
                            Toast.makeText(this, "PDF-Fehler: " + error.getMessage(), Toast.LENGTH_LONG).show();
                        });
                    }
                });
            }
            return;
        }
        IntentResult scanResult = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (scanResult != null) {
            if (scanResult.getContents() != null) {
                try {
                    String text = demo.add(scanResult.getContents());
                    scanState.setText(demo.collected() + " von " + demo.total() + " Blöcken gelesen");
                    if (text != null) {
                        restoredText.setText(text);
                        scanState.setText("Vollständig: Originaltext und Prüfsumme stimmen");
                    }
                } catch (Exception error) {
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
            return;
        }
        if (requestCode != PICK_FILE || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        long generation = ++loadGeneration;
        selectedUri = null;
        rawBytes = null;
        exportDemo.setEnabled(false);
        demoPages.setText("Demotest: noch keine Datei gewählt");
        compressedBytes = null;
        pages.setText("– Seiten");
        state.setText("Datei wird lokal geprüft …");
        worker.execute(() -> {
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IllegalStateException("Datei nicht lesbar");
                CountingInputStream tracked = new CountingInputStream(input);
                long size = CompressionSizer.count(tracked);
                long originalSize = tracked.count;
                runOnUiThread(() -> {
                    if (generation != loadGeneration) return;
                    compressedBytes = size;
                    rawBytes = originalSize;
                    selectedUri = uri;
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
            if (rawBytes != null) {
                long demoCodes = (rawBytes + 431) / 432;
                long demoCount = (demoCodes + codeCount - 1) / codeCount;
                demoPages.setText("Demotest ohne Verschlüsselung: " + demoCount
                        + (demoCount == 1 ? " Seite" : " Seiten"));
                exportDemo.setEnabled(rawBytes > 0 && rawBytes <= 1_000_000 && demoCount <= 3);
            }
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

    private static final class CountingInputStream extends FilterInputStream {
        long count;
        CountingInputStream(InputStream input) { super(input); }
        @Override public int read() throws IOException {
            int value = super.read();
            if (value >= 0) count++;
            return value;
        }
        @Override public int read(byte[] bytes, int offset, int length) throws IOException {
            int read = in.read(bytes, offset, length);
            if (read > 0) count += read;
            return read;
        }
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
