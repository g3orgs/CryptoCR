package org.cryptoqr.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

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
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local CQR2 archive workflow with a separate unencrypted print/scan demo. */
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
    private static final int CREATE_ARCHIVE = 6;
    private static final int PICK_ARCHIVE = 7;
    private static final int SAVE_RESTORED = 8;
    private static final int CREATE_ENCRYPTED_PDF = 9;
    private static final int LIVE_SCAN = 10;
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
    private final CqrCollector cqr = new CqrCollector();
    private final LinkedHashSet<String> knownScanKeys = new LinkedHashSet<>();
    private TextView scanState;
    private TextView restoredText;
    private TextView demoPages;
    private Button exportDemo;
    private Button exportArchive;
    private Button exportEncryptedPdf;
    private Button unlockQr;
    private Uri selectedUri;
    private String sourceName;
    private File pendingPhoto;
    private byte[] pendingRestored;
    private byte[] readyArchive;
    private int screen;
    private int densityChoice = 1;
    private int reserveChoice = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DiagnosticLog.init(this);
        CrashRecorder.install(this);
        DiagnosticLog.record("MAIN_CREATE restored=" + (savedInstanceState != null));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (savedInstanceState != null) {
            String photoPath = savedInstanceState.getString("pendingPhotoPath");
            if (photoPath != null) pendingPhoto = new File(photoPath);
            screen = savedInstanceState.getInt("activeScreen", 0);
            String selected = savedInstanceState.getString("selectedUri");
            if (selected != null) selectedUri = Uri.parse(selected);
            sourceName = savedInstanceState.getString("sourceName");
            if (savedInstanceState.containsKey("rawBytes"))
                rawBytes = savedInstanceState.getLong("rawBytes");
            if (savedInstanceState.containsKey("compressedBytes"))
                compressedBytes = savedInstanceState.getLong("compressedBytes");
            densityChoice = savedInstanceState.getInt("densityChoice", 1);
            reserveChoice = savedInstanceState.getInt("reserveChoice", 1);
        }

        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (screen == 1) showEncrypt();
        else if (screen == 2) showDecrypt();
        else showHome();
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
        TextView notice = label("CQR2 ist eine neue Testimplementierung; noch nicht sicherheitsgeprüft.",
                14, true, PRIMARY);
        addWithTopMargin(content, notice, 28);
        addActionCard(content, "Verschlüsseln", "Datei und Druckseiten vorbereiten",
                LAVENDER, this::showEncrypt);
        addActionCard(content, "Entschlüsseln", "QR-Codes scannen oder Datei laden",
                MINT, this::showDecrypt);
        TextView local = label("Alles bleibt lokal auf diesem Gerät", 14, false, MUTED);
        addWithTopMargin(content, local, 40);
        String logName = DiagnosticLog.downloadName();
        TextView diagnostic = label(logName == null
                ? "Diagnose: Download-Datei derzeit nicht verfügbar"
                : "Diagnose: Downloads/" + logName, 12, false, MUTED);
        addWithTopMargin(content, diagnostic, 12);
        addStyledButton(content, "Diagnose teilen", false, 12, this::shareDiagnosticLog);
    }

    private void shareDiagnosticLog() {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, DiagnosticLog.read());
        try {
            startActivity(Intent.createChooser(share, "CryptoQR-Diagnose teilen"));
        } catch (RuntimeException error) {
            Toast.makeText(this, "Keine App zum Teilen verfügbar", Toast.LENGTH_LONG).show();
        }
    }

    private void showEncrypt() {
        screen = 1;
        LinearLayout content = newPage("Verschlüsseln", "DATEI UND DRUCKVORSCHAU",
                "Datei auswählen", "Danach siehst du sofort, wie viele Druckseiten benötigt werden.");
        TextView warning = label("CQR2-Datei und CQR2-PDF sind verschlüsselt. Das Test-PDF unten ist Klartext.",
                14, true, PRIMARY);
        addWithTopMargin(content, warning, 26);
        TextView fileLabel = label("Quelldatei", 16, true, INK);
        addWithTopMargin(content, fileLabel, 28);
        state = label(sourceName == null ? "Noch keine Datei gewählt" : sourceName,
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
        density.setSelection(densityChoice);
        content.addView(density);
        TextView reserveLabel = label("Ausfallschutz (für spätere verschlüsselte Archive)",
                16, true, INK);
        addWithTopMargin(content, reserveLabel, 18);
        reserve = new Spinner(this);
        reserve.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, RESERVE_LABELS));
        reserve.setSelection(reserveChoice);
        content.addView(reserve);
        density.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));
        reserve.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));
        exportArchive = addStyledButton(content, "Verschlüsseltes Archiv (.cqr) erstellen",
                true, 26, this::createArchive);
        exportArchive.setEnabled(selectedUri != null);
        exportEncryptedPdf = addStyledButton(content,
                "Verschlüsseltes QR-PDF erstellen", true, 12, this::createEncryptedPdf);
        exportEncryptedPdf.setEnabled(selectedUri != null);
        exportDemo = addStyledButton(content, "Unverschlüsseltes Test-PDF erstellen", false,
                12, this::createDemoPdf);
        exportDemo.setEnabled(selectedUri != null);
        updatePages();
    }

    private void showDecrypt() {
        screen = 2;
        LinearLayout content = newPage("Entschlüsseln", "ARCHIV ODER QR-CODES",
                "Daten wiederherstellen", "Öffne eine CQR-Datei oder lies die QR-Codes"
                        + " vom Ausdruck ein. Die Reihenfolge ist egal.");
        addStyledButton(content, "Verschlüsseltes Archiv (.cqr) öffnen", true,
                28, this::pickArchive);
        TextView demoLabel = label("QR-Scan und Dateiimport: CQR2, CQR1 oder Klartext-Demo",
                14, true, PRIMARY);
        addWithTopMargin(content, demoLabel, 28);
        addStyledButton(content, "QR-Codes fortlaufend scannen", true, 36,
                this::startCameraScan);
        addStyledButton(content, "PDF oder Bilder wählen", false, 12, this::pickQrFiles);
        addStyledButton(content, "Systemkamera nutzen", false, 12, this::takeQrPhoto);

        LinearLayout progress = card(MINT);
        progress.addView(label("EINGELESENE CODES", 13, true, PRIMARY));
        scanState = label(demo.collected() == 0 ? "Noch keine Codes gelesen"
                : demo.collected() + " von " + demo.total() + " Blöcken gelesen",
                25, true, INK);
        addWithTopMargin(progress, scanState, 10);
        addWithTopMargin(content, progress, 30);
        unlockQr = addStyledButton(content, "CQR1-Archiv mit Kennwort öffnen", true,
                16, this::unlockReadyQr);
        unlockQr.setVisibility(readyArchive == null ? View.GONE : View.VISIBLE);
        restoredText = label("", 16, false, INK);
        restoredText.setTextIsSelectable(true);
        addWithTopMargin(content, restoredText, 24);
        addStyledButton(content, "Scanliste leeren", false, 20, () -> {
            demo.clear();
            cqr.clear();
            knownScanKeys.clear();
            readyArchive = null;
            scanState.setText("Noch keine Codes gelesen");
            restoredText.setText("");
            unlockQr.setVisibility(View.GONE);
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
        state.putInt("activeScreen", screen);
        if (selectedUri != null) state.putString("selectedUri", selectedUri.toString());
        if (sourceName != null) state.putString("sourceName", sourceName);
        if (rawBytes != null) state.putLong("rawBytes", rawBytes);
        if (compressedBytes != null) state.putLong("compressedBytes", compressedBytes);
        state.putInt("densityChoice", density != null ? density.getSelectedItemPosition() : densityChoice);
        state.putInt("reserveChoice", reserve != null ? reserve.getSelectedItemPosition() : reserveChoice);
        DiagnosticLog.record("MAIN_SAVE_STATE screen=" + screen);
        super.onSaveInstanceState(state);
    }

    private void pickFile() {
        DiagnosticLog.record("PICK_FILE_LAUNCH screen=" + screen);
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

    private void createArchive() {
        if (selectedUri == null) return;
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        create.addCategory(Intent.CATEGORY_OPENABLE);
        create.setType("application/octet-stream");
        create.putExtra(Intent.EXTRA_TITLE, "CryptoQR-Archiv.cqr");
        startActivityForResult(create, CREATE_ARCHIVE);
    }

    private void createEncryptedPdf() {
        if (selectedUri == null || compressedBytes == null) return;
        int perPage = CODES_PER_PAGE[density.getSelectedItemPosition()];
        int parity = reserve.getSelectedItemPosition();
        long pageCount = PageEstimator.pagesNamed(compressedBytes,
                CqrArchive.fileNameByteLength(sourceName), perPage, parity);
        if (pageCount > 50) {
            new AlertDialog.Builder(this).setTitle("Zu viele Druckseiten")
                    .setMessage(pageCount + " Seiten wären nötig. Dieses Testprofil ist auf 50 Seiten begrenzt.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        create.addCategory(Intent.CATEGORY_OPENABLE);
        create.setType("application/pdf");
        create.putExtra(Intent.EXTRA_TITLE, "CryptoQR-CQR1.pdf");
        startActivityForResult(create, CREATE_ENCRYPTED_PDF);
    }

    private void unlockReadyQr() {
        if (readyArchive == null) return;
        showPasswordDialog("QR-Archiv entschlüsseln", false, password -> {
            byte[] archive = readyArchive;
            worker.execute(() -> decryptAndOfferSave(archive, password));
        });
    }

    private void pickArchive() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(pick, PICK_ARCHIVE);
    }

    private void showPasswordDialog(String title, boolean confirm,
                                    java.util.function.Consumer<char[]> accepted) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), 0);
        EditText first = new EditText(this);
        first.setHint("Masterkennwort");
        first.setInputType(129);
        box.addView(first);
        EditText second = null;
        if (confirm) {
            TextView guidance = label("Für Offline-Backups: mindestens 16 zufällige Zeichen "
                    + "oder 6 zufällige Wörter. Ein selbst gewähltes kurzes Kennwort kann "
                    + "trotz Argon2id erraten werden.", 14, false, MUTED);
            box.addView(guidance);
            second = new EditText(this);
            second.setHint("Masterkennwort wiederholen");
            second.setInputType(129);
            box.addView(second);
        }
        EditText repeated = second;
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(box)
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Weiter", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String value = first.getText().toString();
                    if (value.isEmpty()) {
                        first.setError("Kennwort fehlt");
                        return;
                    }
                    if (confirm && !value.equals(repeated.getText().toString())) {
                        repeated.setError("Kennwörter stimmen nicht überein");
                        return;
                    }
                    char[] password = value.toCharArray();
                    first.getText().clear();
                    if (repeated != null) repeated.getText().clear();
                    dialog.dismiss();
                    accepted.accept(password);
                }));
        dialog.show();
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
            Intent scan = new Intent(this, ContinuousScanActivity.class);
            scan.putStringArrayListExtra(ContinuousScanActivity.EXTRA_KNOWN_KEYS,
                    new ArrayList<>(knownScanKeys));
            startActivityForResult(scan, LIVE_SCAN);
        } catch (RuntimeException error) {
            Toast.makeText(this, "Kamera konnte nicht gestartet werden: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        if (requestCode == REQUEST_CAMERA) {
            DiagnosticLog.record("CAMERA_PERMISSION_RESULT "
                    + (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED
                    ? "granted" : "denied"));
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
        DiagnosticLog.record("ACTIVITY_RESULT request=" + requestCode
                + " result=" + resultCode + " screen=" + screen);
        if (requestCode == PICK_FILE && (screen != 1 || state == null || pages == null
                || exportDemo == null || exportArchive == null || exportEncryptedPdf == null)) {
            DiagnosticLog.record("RESTORE_ENCRYPT_SCREEN_FOR_RESULT");
            showEncrypt();
        }
        if (requestCode == LIVE_SCAN) {
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> scans = data.getStringArrayListExtra(
                        ContinuousScanActivity.EXTRA_FRAMES);
                if (scans != null) {
                    int accepted = 0;
                    for (String frame : scans) {
                        try {
                            addScannedFrame(frame);
                            accepted++;
                        } catch (Exception error) {
                            Toast.makeText(this, "QR-Code: " + error.getMessage(),
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                    if (accepted > 0) {
                        Toast.makeText(this, accepted + " QR-Codes vom Scanner erhalten",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            }
            return;
        }
        if (requestCode == CREATE_ENCRYPTED_PDF) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri target = data.getData();
                Uri source = selectedUri;
                String originalName = sourceName;
                int perPage = CODES_PER_PAGE[density.getSelectedItemPosition()];
                int parity = reserve.getSelectedItemPosition();
                showPasswordDialog("QR-PDF verschlüsseln", true, password -> worker.execute(() -> {
                    byte[] input = null;
                    byte[] archive = null;
                    try {
                        input = readLimited(source, CqrArchive.MAX_INPUT);
                        archive = CqrArchive.encryptNamed(input, originalName, password);
                        try (OutputStream output = getContentResolver().openOutputStream(target)) {
                            if (output == null) throw new IOException("Zieldatei nicht beschreibbar");
                            DemoPdfWriter.writeEncrypted(archive, perPage, parity, output);
                        }
                        runOnUiThread(() -> Toast.makeText(this,
                                "Verschlüsseltes QR-PDF gespeichert", Toast.LENGTH_LONG).show());
                    } catch (Exception error) {
                        runOnUiThread(() -> Toast.makeText(this,
                                "PDF-Fehler: " + error.getMessage(), Toast.LENGTH_LONG).show());
                    } finally {
                        Arrays.fill(password, '\0');
                        if (input != null) Arrays.fill(input, (byte) 0);
                        if (archive != null) Arrays.fill(archive, (byte) 0);
                    }
                }));
            }
            return;
        }
        if (requestCode == CREATE_ARCHIVE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri target = data.getData();
                Uri source = selectedUri;
                String originalName = sourceName;
                showPasswordDialog("Archiv verschlüsseln", true, password -> worker.execute(() -> {
                    byte[] input = null;
                    byte[] archive = null;
                    try {
                        input = readLimited(source, CqrArchive.MAX_INPUT);
                        archive = CqrArchive.encryptNamed(input, originalName, password);
                        try (OutputStream output = getContentResolver().openOutputStream(target)) {
                            if (output == null) throw new IOException("Zieldatei nicht beschreibbar");
                            output.write(archive);
                        }
                        runOnUiThread(() -> Toast.makeText(this,
                                "Verschlüsseltes CQR1-Archiv gespeichert", Toast.LENGTH_LONG).show());
                    } catch (Exception error) {
                        runOnUiThread(() -> Toast.makeText(this,
                                "Archivfehler: " + error.getMessage(), Toast.LENGTH_LONG).show());
                    } finally {
                        Arrays.fill(password, '\0');
                        if (input != null) Arrays.fill(input, (byte) 0);
                        if (archive != null) Arrays.fill(archive, (byte) 0);
                    }
                }));
            }
            return;
        }
        if (requestCode == PICK_ARCHIVE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri source = data.getData();
                showPasswordDialog("Archiv entschlüsseln", false, password -> worker.execute(() -> {
                    try {
                        byte[] archive = readLimited(source, CqrArchive.MAX_INPUT + 4096);
                        decryptAndOfferSave(archive, password);
                        Arrays.fill(archive, (byte) 0);
                    } catch (Exception error) {
                        runOnUiThread(() -> Toast.makeText(this,
                                "Entschlüsselung: " + error.getMessage(), Toast.LENGTH_LONG).show());
                    } finally {
                        Arrays.fill(password, '\0');
                    }
                }));
            }
            return;
        }
        if (requestCode == SAVE_RESTORED) {
            byte[] restored = pendingRestored;
            pendingRestored = null;
            if (restored != null) {
                if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                    try (OutputStream output = getContentResolver().openOutputStream(data.getData())) {
                        if (output == null) throw new IOException("Zieldatei nicht beschreibbar");
                        output.write(restored);
                        Toast.makeText(this, "Originaldatei gespeichert", Toast.LENGTH_LONG).show();
                    } catch (Exception error) {
                        Toast.makeText(this, "Speichern: " + error.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
                Arrays.fill(restored, (byte) 0);
            }
            return;
        }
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
        if (requestCode != PICK_FILE || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        DiagnosticLog.record("PICK_FILE_RESULT_URI_RECEIVED");
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            DiagnosticLog.record("PICK_FILE_PERMISSION_PERSISTED");
        } catch (RuntimeException error) {
            DiagnosticLog.record("PICK_FILE_PERMISSION_TRANSIENT");
        }
        long generation = ++loadGeneration;
        selectedUri = null;
        sourceName = null;
        rawBytes = null;
        exportDemo.setEnabled(false);
        exportArchive.setEnabled(false);
        exportEncryptedPdf.setEnabled(false);
        demoPages.setText("Demotest: noch keine Datei gewählt");
        compressedBytes = null;
        pages.setText("– Seiten");
        state.setText("Datei wird lokal geprüft …");
        worker.execute(() -> {
            DiagnosticLog.record("PICK_FILE_WORKER_START");
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IllegalStateException("Datei nicht lesbar");
                DiagnosticLog.record("PICK_FILE_STREAM_OPENED");
                String originalName = readDisplayName(uri);
                CqrArchive.fileNameByteLength(originalName);
                DiagnosticLog.record("PICK_FILE_NAME_VALIDATED");
                CountingInputStream tracked = new CountingInputStream(input);
                long size = CompressionSizer.count(tracked);
                long originalSize = tracked.count;
                DiagnosticLog.record("PICK_FILE_COMPRESSED original_bytes=" + originalSize
                        + " zlib_bytes=" + size);
                runOnUiThread(() -> {
                    if (generation != loadGeneration) return;
                    try {
                        DiagnosticLog.record("PICK_FILE_UI_UPDATE_START screen=" + screen);
                        compressedBytes = size;
                        rawBytes = originalSize;
                        selectedUri = uri;
                        sourceName = originalName;
                        if (screen != 1 || state == null) showEncrypt();
                        state.setText(originalName);
                        updatePages();
                        DiagnosticLog.record("PICK_FILE_UI_UPDATE_DONE");
                    } catch (RuntimeException error) {
                        DiagnosticLog.recordException("PICK_FILE_UI_ERROR", error);
                        if (state != null) state.setText("Datei konnte nicht angezeigt werden");
                        Toast.makeText(this, "Dateivorschau fehlgeschlagen", Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception error) {
                DiagnosticLog.recordException("PICK_FILE_WORKER_ERROR", error);
                runOnUiThread(() -> {
                    if (generation != loadGeneration) return;
                    state.setText("Datei konnte nicht gelesen werden");
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private byte[] readLimited(Uri uri, int maximum) throws IOException {
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("Datei nicht lesbar");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > maximum) {
                    throw new IllegalArgumentException("Datei zu groß (maximal " + maximum + " Bytes)");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private String readDisplayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) {
                    String name = cursor.getString(column);
                    if (name != null && !name.isEmpty()) return name;
                }
            }
        }
        throw new IllegalArgumentException("Originaldateiname nicht verfügbar");
    }

    private String mimeForName(String name) {
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot + 1 < name.length()) {
            String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
            if (mime != null) return mime;
        }
        return "application/octet-stream";
    }

    private void decryptAndOfferSave(byte[] archive, char[] password) {
        try {
            CqrArchive.RestoredFile result = CqrArchive.decryptFile(archive, password);
            byte[] restored = result.bytes;
            String name = result.name != null ? result.name : RestoredFileType.name(restored);
            runOnUiThread(() -> {
                if (pendingRestored != null) Arrays.fill(pendingRestored, (byte) 0);
                pendingRestored = restored;
                Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                save.addCategory(Intent.CATEGORY_OPENABLE);
                save.setType(mimeForName(name));
                save.putExtra(Intent.EXTRA_TITLE, name);
                startActivityForResult(save, SAVE_RESTORED);
            });
        } catch (Exception error) {
            runOnUiThread(() -> Toast.makeText(this,
                    "Entschlüsselung: " + error.getMessage(), Toast.LENGTH_LONG).show());
        } finally {
            Arrays.fill(password, '\0');
        }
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
                    List<String> validFrames = new ArrayList<>();
                    for (String frame : frames) {
                        if ((frame.startsWith("CQD1") || frame.startsWith("CQR1")
                                || frame.startsWith("CQR2"))
                                && frame.length() == 694) {
                            validFrames.add(frame);
                        }
                    }
                    if (validFrames.isEmpty()) {
                        scanState.setText(frames.size() + " QR-Codes erkannt, aber kein CQR-Code");
                        return;
                    }
                    try {
                        for (String frame : validFrames) addScannedFrame(frame);
                        Toast.makeText(this, validFrames.size() + " QR-Codes aus Datei gelesen",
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

    private void addScannedFrame(String frame) throws Exception {
        if (frame.startsWith("CQR1") || frame.startsWith("CQR2")) {
            if (readyArchive != null) return;
            byte[] archive = cqr.add(frame);
            knownScanKeys.add(frame.substring(0, 43));
            scanState.setText(cqr.collected() + " von " + cqr.total() + " Codes gelesen");
            if (archive != null) {
                readyArchive = archive;
                scanState.setText("QR-Blöcke vollständig; Kennwort zur Echtheitsprüfung nötig");
                unlockQr.setVisibility(View.VISIBLE);
                unlockReadyQr();
            }
        } else {
            addDemoFrame(frame);
            knownScanKeys.add(frame.substring(0, 43));
        }
    }

    private void updatePages() {
        if (compressedBytes == null || density == null || reserve == null) return;
        try {
            int codeCount = CODES_PER_PAGE[density.getSelectedItemPosition()];
            int reserveCount = reserve.getSelectedItemPosition();
            long count = PageEstimator.pagesNamed(compressedBytes,
                    CqrArchive.fileNameByteLength(sourceName), codeCount, reserveCount);
            pages.setText(count == 1 ? "1 Seite" : count + " Seiten");
            if (rawBytes != null) {
                long demoCodes = (rawBytes + 431) / 432;
                long demoCount = (demoCodes + codeCount - 1) / codeCount;
                demoPages.setText("Demotest ohne Verschlüsselung: " + demoCount
                        + (demoCount == 1 ? " Seite" : " Seiten"));
                exportDemo.setEnabled(rawBytes > 0 && rawBytes <= 1_000_000 && demoCount <= 3);
                exportArchive.setEnabled(rawBytes <= CqrArchive.MAX_INPUT);
                exportEncryptedPdf.setEnabled(rawBytes <= CqrArchive.MAX_INPUT);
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
        if (pendingRestored != null) Arrays.fill(pendingRestored, (byte) 0);
        worker.shutdownNow();
        super.onDestroy();
    }
}
