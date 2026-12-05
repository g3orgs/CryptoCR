package org.cryptoqr.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
import androidx.core.content.FileProvider;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.File;
import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local page preview and an unencrypted print/scan round trip. */
public final class MainActivity extends Activity {
    private static final int BACKGROUND = Color.rgb(248, 247, 253);
    private static final int INK = Color.rgb(33, 30, 41);
    private static final int MUTED = Color.rgb(104, 100, 115);
    private static final int PRIMARY = Color.rgb(90, 74, 168);
    private static final int LAVENDER = Color.rgb(234, 228, 250);
    private static final int MINT = Color.rgb(226, 242, 236);
    private static final int WHITE = Color.WHITE;
    private static final int PICK_FILE = 1;
    private static final int CREATE_DEMO_PDF = 2;
    private static final int PICK_QR_FILES = 3;
    private static final int REQUEST_CAMERA = 4;
    private static final int TAKE_QR_PHOTO = 5;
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
    private File pendingPhoto;
    private int screen;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashRecorder.install(this);
        if (savedInstanceState != null) {
            String photoPath = savedInstanceState.getString("pendingPhotoPath");
            if (photoPath != null) pendingPhoto = new File(photoPath);
        }

        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        showHome();
    }

    private LinearLayout newPage(String title, String eyebrow, String heading, String description) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(20), dp(24), dp(32));
        content.setBackgroundColor(BACKGROUND);
        if (screen != 0) {
            TextView back = label("‹  " + title, 23, true, INK);
            back.setMinHeight(dp(56));
            back.setGravity(Gravity.CENTER_VERTICAL);
            back.setOnClickListener(v -> showHome());
            content.addView(back);
        } else {
            TextView brand = label(title, 25, true, INK);
            addWithTopMargin(content, brand, 12);
        }
        TextView kicker = label(eyebrow, 13, true, PRIMARY);
        addWithTopMargin(content, kicker, screen == 0 ? 56 : 52);
        TextView headline = label(heading, 36, true, INK);
        addWithTopMargin(content, headline, 16);
        TextView desc = label(description, 16, false, MUTED);
        addWithTopMargin(content, desc, 14);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content);
        setContentView(scroll);
        return content;
    }

    private void showHome() {
        screen = 0;
        LinearLayout content = newPage("CryptoQR", "DEIN ARCHIV AUF PAPIER",
                "Was möchtest du tun?",
                "Erstelle ein QR-Archiv oder stelle Daten aus einem Ausdruck wieder her.");
        TextView notice = label("Testversion: PDF und QR-Daten sind noch unverschlüsselt.",
                14, true, PRIMARY);
        addWithTopMargin(content, notice, 28);
        addActionCard(content, "Verschlüsseln", "Datei und Druckseiten vorbereiten",
                LAVENDER, this::showEncrypt);
        addActionCard(content, "Entschlüsseln", "QR-Codes scannen oder Datei laden",
                MINT, this::showDecrypt);
        TextView local = label("Alles bleibt lokal auf diesem Gerät", 14, false, MUTED);
        addWithTopMargin(content, local, 40);
    }

    private void showEncrypt() {
        screen = 1;
        LinearLayout content = newPage("Verschlüsseln", "DATEI UND DRUCKVORSCHAU",
                "Datei auswählen", "Danach siehst du sofort, wie viele Druckseiten benötigt werden.");
        TextView warning = label("Demotest ohne Verschlüsselung – keine echten Kennwörter verwenden.",
                14, true, PRIMARY);
        addWithTopMargin(content, warning, 26);
        TextView fileLabel = label("Quelldatei", 16, true, INK);
        addWithTopMargin(content, fileLabel, 28);
        state = label(selectedUri == null ? "Noch keine Datei gewählt" : "Datei gewählt",
                16, false, MUTED);
        addWithTopMargin(content, state, 10);
        addStyledButton(content, "Datei auswählen", false, 16, this::pickFile);

        LinearLayout preview = card(LAVENDER);
        TextView previewLabel = label("DRUCKVORSCHAU", 13, true, PRIMARY);
        preview.addView(previewLabel);
        pages = label("– Seiten", 36, true, INK);
        addWithTopMargin(preview, pages, 10);
        demoPages = label("Demotest: noch keine Datei gewählt", 14, false, MUTED);
        addWithTopMargin(preview, demoPages, 8);
        addWithTopMargin(content, preview, 28);

        TextView densityLabel = label("QR-Codes pro A4-Seite", 16, true, INK);
        addWithTopMargin(content, densityLabel, 24);
        density = new Spinner(this);
        density.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"6", "8", "10", "12"}));
        density.setSelection(1);
        content.addView(density);
        TextView reserveLabel = label("Ausfallschutz (für spätere verschlüsselte Archive)",
                16, true, INK);
        addWithTopMargin(content, reserveLabel, 18);
        reserve = new Spinner(this);
        reserve.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, RESERVE_LABELS));
        reserve.setSelection(1);
        content.addView(reserve);
        density.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));
        reserve.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));
        exportDemo = addStyledButton(content, "Unverschlüsseltes Test-PDF erstellen", true,
                26, this::createDemoPdf);
        exportDemo.setEnabled(selectedUri != null);
        updatePages();
    }

    private void showDecrypt() {
        screen = 2;
        LinearLayout content = newPage("Entschlüsseln", "DRUCKTEST · OHNE VERSCHLÜSSELUNG",
                "QR-Codes einlesen", "Scanne den Ausdruck oder lade ein PDF beziehungsweise Bilder."
                        + " Die Reihenfolge ist egal.");
        addStyledButton(content, "Kamera öffnen", true, 36, this::startCameraScan);
        addStyledButton(content, "PDF oder Bilder wählen", false, 12, this::pickQrFiles);
        addStyledButton(content, "Systemkamera nutzen", false, 12, this::takeQrPhoto);

        LinearLayout progress = card(MINT);
        progress.addView(label("EINGELESENE CODES", 13, true, PRIMARY));
        scanState = label(demo.collected() == 0 ? "Noch keine Codes gelesen"
                : demo.collected() + " von " + demo.total() + " Blöcken gelesen",
                25, true, INK);
        addWithTopMargin(progress, scanState, 10);
        addWithTopMargin(content, progress, 30);
        restoredText = label("", 16, false, INK);
        restoredText.setTextIsSelectable(true);
        addWithTopMargin(content, restoredText, 24);
        addStyledButton(content, "Scanliste leeren", false, 20, () -> {
            demo.clear();
            scanState.setText("Noch keine Codes gelesen");
            restoredText.setText("");
        });
        if (!CrashRecorder.last(this).isEmpty()) {
            addStyledButton(content, "Letzten App-Absturz anzeigen", false, 12, () -> {
                TextView report = label(CrashRecorder.last(this), 13, false, INK);
                report.setTextIsSelectable(true);
                report.setPadding(dp(16), dp(12), dp(16), dp(12));
                ScrollView reportScroll = new ScrollView(this);
                reportScroll.addView(report);
                new AlertDialog.Builder(this).setTitle("Absturzdiagnose")
                        .setView(reportScroll).setPositiveButton("Schließen", null).show();
            });
        }
    }

    private TextView label(String value, int sp, boolean bold, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private LinearLayout card(int color) {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(dp(20), dp(22), dp(20), dp(22));
        view.setBackground(rounded(color, 28));
        return view;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    private void addActionCard(LinearLayout content, String title, String description,
                               int color, Runnable action) {
        LinearLayout view = card(color);
        TextView arrow = label("↗", 28, false, MUTED);
        arrow.setGravity(Gravity.END);
        view.addView(arrow);
        addWithTopMargin(view, label(title, 26, true, INK), 24);
        addWithTopMargin(view, label(description, 16, false, MUTED), 6);
        view.setMinimumHeight(dp(148));
        view.setOnClickListener(v -> action.run());
        addWithTopMargin(content, view, 24);
    }

    private Button addStyledButton(LinearLayout content, String title, boolean primary,
                                   int topDp, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setTextColor(primary ? WHITE : INK);
        button.setBackground(rounded(primary ? PRIMARY : WHITE, 18));
        button.setMinHeight(dp(56));
        button.setOnClickListener(v -> action.run());
        addWithTopMargin(content, button, topDp);
        return button;
    }

    @Override
    public void onBackPressed() {
        if (screen != 0) showHome();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        if (pendingPhoto != null) state.putString("pendingPhotoPath", pendingPhoto.getAbsolutePath());
        super.onSaveInstanceState(state);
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

    private void startCameraScan() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            Toast.makeText(this, "Keine Kamera verfügbar – bitte Datei importieren", Toast.LENGTH_LONG).show();
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA);
            return;
        }
        try {
            new IntentIntegrator(this)
                    .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
                    .setOrientationLocked(false)
                    .setPrompt("Einen CQD1-Democode scannen")
                    .setBeepEnabled(false)
                    .initiateScan();
        } catch (RuntimeException error) {
            Toast.makeText(this, "Kamera konnte nicht gestartet werden: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        if (requestCode == REQUEST_CAMERA) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
                startCameraScan();
            } else {
                Toast.makeText(this, "Kamerazugriff nicht erlaubt – bitte Datei importieren",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private void pickQrFiles() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        pick.putExtra(Intent.EXTRA_MIME_TYPES,
                new String[]{"application/pdf", "image/*", "text/plain"});
        pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(pick, PICK_QR_FILES);
    }

    private void takeQrPhoto() {
        Intent camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        try {
            File directory = new File(getCacheDir(), "camera");
            if (!directory.exists() && !directory.mkdirs()) {
                throw new IOException("Kamera-Zwischenspeicher nicht verfügbar");
            }
            pendingPhoto = File.createTempFile("cryptoqr-", ".jpg", directory);
            Uri target = FileProvider.getUriForFile(this,
                    getPackageName() + ".fileprovider", pendingPhoto);
            camera.putExtra(MediaStore.EXTRA_OUTPUT, target);
            camera.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(camera, TAKE_QR_PHOTO);
        } catch (Exception error) {
            if (pendingPhoto != null) pendingPhoto.delete();
            pendingPhoto = null;
            Toast.makeText(this, "Systemkamera: " + error.getMessage(), Toast.LENGTH_LONG).show();
        }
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
        if (requestCode == PICK_QR_FILES) {
            if (resultCode == RESULT_OK && data != null) {
                List<Uri> uris = new ArrayList<>();
                if (data.getData() != null) uris.add(data.getData());
                ClipData clips = data.getClipData();
                if (clips != null) {
                    for (int i = 0; i < clips.getItemCount(); i++) {
                        uris.add(clips.getItemAt(i).getUri());
                    }
                }
                if (!uris.isEmpty()) importQrFiles(uris, null);
            }
            return;
        }
        if (requestCode == TAKE_QR_PHOTO) {
            File photo = pendingPhoto;
            pendingPhoto = null;
            if (photo != null) {
                if (resultCode == RESULT_OK) {
                    Uri uri = FileProvider.getUriForFile(this,
                            getPackageName() + ".fileprovider", photo);
                    importQrFiles(Collections.singletonList(uri), photo);
                } else {
                    photo.delete();
                }
            }
            return;
        }
        IntentResult scanResult = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (scanResult != null) {
            if (scanResult.getContents() != null) {
                try {
                    addDemoFrame(scanResult.getContents());
                } catch (Exception error) {
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                }
            } else {
                scanState.setText("Live-Scanner ohne Ergebnis beendet. Systemkamera oder PDF nutzen.");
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

    private void importQrFiles(List<Uri> uris, File cleanup) {
        scanState.setText("QR-Dateien werden lokal gelesen …");
        worker.execute(() -> {
            try {
                LinkedHashSet<String> frames = new LinkedHashSet<>();
                for (Uri uri : uris) frames.addAll(QrFileReader.read(getContentResolver(), uri));
                runOnUiThread(() -> {
                    if (frames.isEmpty()) {
                        scanState.setText("Kein QR-Code in der Datei erkannt");
                        return;
                    }
                    List<String> demoFrames = new ArrayList<>();
                    for (String frame : frames) {
                        if (frame.startsWith("CQD1") && frame.length() == 694) {
                            demoFrames.add(frame);
                        }
                    }
                    if (demoFrames.isEmpty()) {
                        scanState.setText(frames.size() + " QR-Codes erkannt, aber kein CQD1-Democode");
                        return;
                    }
                    try {
                        for (String frame : demoFrames) addDemoFrame(frame);
                        Toast.makeText(this, demoFrames.size() + " QR-Codes aus Datei gelesen",
                                Toast.LENGTH_LONG).show();
                    } catch (Exception error) {
                        Toast.makeText(this, "Importfehler: " + error.getMessage(),
                                Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    scanState.setText("QR-Datei konnte nicht gelesen werden");
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                });
            } finally {
                if (cleanup != null) cleanup.delete();
            }
        });
    }

    private void addDemoFrame(String frame) throws Exception {
        String text = demo.add(frame);
        scanState.setText(demo.collected() + " von " + demo.total() + " Blöcken gelesen");
        if (text != null) {
            restoredText.setText(text);
            scanState.setText("Vollständig: Originaltext und Prüfsumme stimmen");
        }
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
