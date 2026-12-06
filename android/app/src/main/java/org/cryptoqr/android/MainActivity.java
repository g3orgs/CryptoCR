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
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.webkit.MimeTypeMap;
import android.content.res.ColorStateList;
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

import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local encrypted QR-PDF export and archive recovery workflow. */
public final class MainActivity extends Activity {
    private AppTheme palette;
    private static final int PICK_FILE = 1;
    private static final int PICK_QR_FILES = 3;
    private static final int REQUEST_CAMERA = 4;
    private static final int LIVE_SCAN = 10;
    private static final int PICK_OUTPUT_FOLDER = 11;
    private static final int PICK_DEMO_FOLDER = 12;
    private static final int SETTINGS = 3;
    private static final int ABOUT = 4;
    private static final String[] RESERVE_LABELS = {"Keine", "1 je Gruppe", "2 je Gruppe"};

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Spinner gridPicker;
    private Spinner reserve;
    private PrintPreview preview;
    private TextView state;
    private Long compressedBytes;
    private Long rawBytes;
    private boolean loadingSource;
    private Button pickSourceButton;
    private Button demoSourceButton;
    private final DemoCollector demo = new DemoCollector();
    private final CqrCollector cqr = new CqrCollector();
    private final LinkedHashSet<String> knownScanKeys = new LinkedHashSet<>();
    private TextView scanState;
    private TextView restoredText;
    private Button exportEncryptedPdf;
    private Button unlockQr;
    private Uri selectedUri;
    private String sourceName;
    private byte[] readyArchive;
    private int screen;
    private Runnable removeSystemBack;
    private int gridChoice = PrintGrid.TWO_BY_FOUR.ordinal();
    private int reserveChoice = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        palette = AppTheme.apply(this);
        super.onCreate(savedInstanceState);
        DiagnosticLog.init(this);
        CrashRecorder.install(this);
        CrashRecorder.importLast(this);
        DiagnosticLog.record("MAIN_CREATE restored=" + (savedInstanceState != null));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (savedInstanceState != null) {
            screen = savedInstanceState.getInt("activeScreen", 0);
            String selected = savedInstanceState.getString("selectedUri");
            if (selected != null) selectedUri = Uri.parse(selected);
            sourceName = savedInstanceState.getString("sourceName");
            if (savedInstanceState.containsKey("rawBytes"))
                rawBytes = savedInstanceState.getLong("rawBytes");
            if (savedInstanceState.containsKey("compressedBytes"))
                compressedBytes = savedInstanceState.getLong("compressedBytes");
            gridChoice = savedInstanceState.getInt("gridChoice", PrintGrid.TWO_BY_FOUR.ordinal());
            reserveChoice = savedInstanceState.getInt("reserveChoice", 1);
        }

        AppChrome.configureWindow(getWindow(), !palette.dark);
        if (screen == 1) showEncrypt();
        else if (screen == 2) showDecrypt();
        else if (screen == SETTINGS) showSettings();
        else if (screen == ABOUT) showAbout();
        else showHome();
    }

    private LinearLayout newPage(String title) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(8));
        content.setBackgroundColor(palette.background);
        AppChrome.applySafePadding(content);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int touch = dp(48);
        if (screen != 0) {
            bar.addView(AppChrome.iconButton(this, R.drawable.ic_back, "Zurück", this::navigateUp),
                    touch, touch);
        }
        if (screen == 0) {
            android.widget.ImageView logo = new android.widget.ImageView(this);
            logo.setImageResource(R.drawable.cryptoqr_logo);
            logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams mark = new LinearLayout.LayoutParams(dp(38), dp(38));
            mark.setMarginEnd(dp(6));
            bar.addView(logo, mark);
        }
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        if (screen != 0) titles.setPaddingRelative(dp(12), 0, 0, 0);
        titles.addView(label(title, 22, true, palette.text));
        titles.addView(label("Version " + appVersion(), screen == 0 ? 10 : 11, false, palette.muted));
        bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        if (screen == 0) {
            LinearLayout.LayoutParams switchSize = new LinearLayout.LayoutParams(touch, touch);
            switchSize.setMarginEnd(dp(6));
            bar.addView(AppChrome.iconButton(this, palette.dark ? R.drawable.ic_sun : R.drawable.ic_moon,
                    palette.dark ? "Helles Design aktivieren" : "Dunkles Design aktivieren",
                    this::toggleTheme), switchSize);
            bar.addView(AppChrome.iconButton(this, R.drawable.ic_settings, "Einstellungen",
                    this::showSettings), touch, touch);
        }
        if (removeSystemBack != null) removeSystemBack.run();
        removeSystemBack = screen == 0 ? null : AppChrome.handleSystemBack(this, this::navigateUp);
        content.addView(bar);
        setContentView(content);
        return content;
    }

    private void toggleTheme() {
        palette = palette.toggle(this);
        AppChrome.configureWindow(getWindow(), !palette.dark);
        showHome();
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException error) {
            return "unbekannt";
        }
    }

    private void showHome() {
        screen = 0;
        LinearLayout content = newPage("CryptoQR");
        addActionCard(content, "Verschlüsseln", "Datei und Druckseiten vorbereiten",
                palette.lavender, this::showEncrypt);
        addActionCard(content, "Entschlüsseln", "QR-Codes scannen oder Datei laden",
                palette.mint, this::showDecrypt);
    }

    private void showSettings() {
        screen = SETTINGS;
        LinearLayout content = newPage("Einstellungen");
        TextView folder = label(OutputFolder.label(this), 12, true, palette.accent);
        folder.setSingleLine(true);
        folder.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addWithTopMargin(content, folder, 14);
        addStyledButton(content, "Speicherordner wählen", false, 6,
                this::chooseOutputFolder);
        String logName = DiagnosticLog.externalName();
        TextView diagnostic = label(logName == null
                ? "Diagnose nur app-intern – Ordnerzugriff prüfen"
                : "Diagnose: " + logName, 11, false, palette.muted);
        diagnostic.setSingleLine(true);
        diagnostic.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addWithTopMargin(content, diagnostic, 10);
        addStyledButton(content, "Diagnose teilen", false, 8, this::shareDiagnosticLog);
        if (!CrashRecorder.last(this).isEmpty()) {
            addStyledButton(content, "Letzten Absturz anzeigen", false, 8,
                    this::showLastCrash);
        }
        addStyledButton(content, "Über CryptoQR", false, 12, this::showAbout);
    }

    private void showAbout() {
        screen = ABOUT;
        LinearLayout content = newPage("Über CryptoQR");
        LinearLayout info = card(palette.lavender);
        info.addView(label("CryptoQR erstellt druckbare QR-PDFs aus deinen Dateien.", 17, true, palette.text));
        addWithTopMargin(info, label("Dein Kennwort schützt Dateiname und Inhalt. "
                + "Zum Wiederherstellen scannst du den Ausdruck oder öffnest das QR-PDF "
                + "und gibst dein Kennwort ein.", 15, false, palette.text), 8);
        addWithTopMargin(content, info, 12);
    }

    private void showLastCrash() {
        TextView report = label(CrashRecorder.last(this), 13, false, palette.text);
        report.setTextIsSelectable(true);
        report.setPadding(dp(16), dp(12), dp(16), dp(12));
        ScrollView reportScroll = new ScrollView(this);
        reportScroll.addView(report);
        new AlertDialog.Builder(this).setTitle("Absturzdiagnose")
                .setView(reportScroll).setPositiveButton("Schließen", null).show();
    }

    private void chooseOutputFolder() {
        chooseOutputFolder(PICK_OUTPUT_FOLDER);
    }

    private void chooseOutputFolder(int requestCode) {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(pick, requestCode);
    }

    private boolean requireOutputFolder() {
        if (OutputFolder.selected(this) != null) return true;
        new AlertDialog.Builder(this).setTitle("Speicherordner fehlt")
                .setMessage("Wähle einen Ordner für QR-PDFs, wiederhergestellte Dateien "
                        + "und das Diagnoseprotokoll.")
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Ordner wählen", (dialog, button) -> chooseOutputFolder())
                .show();
        return false;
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
        LinearLayout content = newPage("Verschlüsseln");
        LinearLayout form = content;
        LinearLayout proof = content;
        android.content.res.Configuration config = getResources().getConfiguration();
        if (config.screenWidthDp >= 550 && config.screenHeightDp < 480) {
            LinearLayout columns = new LinearLayout(this);
            form = new LinearLayout(this);
            form.setOrientation(LinearLayout.VERTICAL);
            proof = new LinearLayout(this);
            proof.setOrientation(LinearLayout.VERTICAL);
            proof.setPadding(dp(10), 0, 0, 0);
            columns.addView(form, new LinearLayout.LayoutParams(0, -2, 1));
            columns.addView(proof, new LinearLayout.LayoutParams(0, -2, 1));
            content.addView(columns);
        }
        state = label(sourceName == null ? "Noch keine Datei gewählt" : sourceName,
                14, false, palette.text);
        state.setSingleLine(true);
        state.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addWithTopMargin(form, state, 6);
        LinearLayout sourceActions = new LinearLayout(this);
        pickSourceButton = styledButton("Datei auswählen", false, this::pickFile);
        demoSourceButton = styledButton("demo.txt erzeugen", false, this::createDemoFile);
        pickSourceButton.setEnabled(!loadingSource);
        demoSourceButton.setEnabled(!loadingSource);
        sourceActions.addView(pickSourceButton, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams demoParams = new LinearLayout.LayoutParams(0, -2, 1);
        demoParams.setMarginStart(dp(6));
        sourceActions.addView(demoSourceButton, demoParams);
        addWithTopMargin(form, sourceActions, 4);

        LinearLayout options = new LinearLayout(this);
        gridPicker = printOption(options, "A4-Raster", PrintGrid.values(), gridChoice);
        reserve = printOption(options, "Ausfallschutz", RESERVE_LABELS, reserveChoice);
        addWithTopMargin(form, options, 8);

        preview = new PrintPreview(this);
        addWithTopMargin(proof, preview, 6);
        exportEncryptedPdf = addStyledButton(proof,
                "Verschlüsseltes QR-PDF erstellen", true, 8, this::createEncryptedPdf);
        gridPicker.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));
        reserve.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));
        updatePages();
    }

    private Spinner printOption(LinearLayout options, String name, Object[] values, int index) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        TextView caption = label(name, 13, true, palette.text);
        column.addView(caption);
        Spinner picker = new Spinner(this);
        picker.setId(View.generateViewId());
        caption.setLabelFor(picker.getId());
        picker.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, values));
        picker.setSelection(index);
        picker.setMinimumHeight(dp(48));
        column.addView(picker);
        options.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        return picker;
    }

    private void showDecrypt() {
        screen = 2;
        LinearLayout content = newPage("Entschlüsseln");
        addStyledButton(content, "QR-Codes fortlaufend scannen", true, 8,
                this::startCameraScan);
        addStyledButton(content, "PDF oder Bilder wählen", false, 8, this::pickQrFiles);

        LinearLayout progress = card(palette.mint);
        progress.addView(label("EINGELESENE CODES", 11, true, palette.accent));
        scanState = label(demo.collected() == 0 ? "Noch keine Codes gelesen"
                : demo.collected() + " von " + demo.total() + " Blöcken gelesen",
                20, true, palette.text);
        addWithTopMargin(progress, scanState, 3);
        addWithTopMargin(content, progress, 10);
        unlockQr = addStyledButton(content, "QR-Archiv mit Kennwort öffnen", true,
                8, this::unlockReadyQr);
        unlockQr.setVisibility(readyArchive == null ? View.GONE : View.VISIBLE);
        restoredText = label("", 13, false, palette.text);
        restoredText.setMaxLines(2);
        restoredText.setEllipsize(TextUtils.TruncateAt.END);
        restoredText.setTextIsSelectable(true);
        restoredText.setVisibility(View.GONE);
        restoredText.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Wiederhergestellter Testtext")
                .setMessage(restoredText.getText()).setPositiveButton("Schließen", null).show());
        addWithTopMargin(content, restoredText, 8);
        addStyledButton(content, "Scanliste leeren", false, 8, this::clearScan);
    }

    private void clearScan() {
            demo.clear();
            cqr.clear();
            knownScanKeys.clear();
            readyArchive = null;
            scanState.setText("Noch keine Codes gelesen");
            restoredText.setText("");
            restoredText.setVisibility(View.GONE);
            unlockQr.setVisibility(View.GONE);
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
        view.setPadding(dp(14), dp(12), dp(14), dp(12));
        view.setBackground(rounded(color, 18));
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
        addWithTopMargin(view, label(title, 22, true, palette.text), 2);
        addWithTopMargin(view, label(description, 13, false, palette.muted), 3);
        view.setMinimumHeight(dp(92));
        view.setOnClickListener(v -> action.run());
        addWithTopMargin(content, view, 12);
    }

    private Button addStyledButton(LinearLayout content, String title, boolean primary,
                                   int topDp, Runnable action) {
        Button button = styledButton(title, primary, action);
        addWithTopMargin(content, button, topDp);
        return button;
    }

    private Button styledButton(String title, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setTextColor(new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{palette.muted, primary ? palette.onAccent : palette.text}));
        android.graphics.drawable.StateListDrawable background = new android.graphics.drawable.StateListDrawable();
        background.addState(new int[]{-android.R.attr.state_enabled}, rounded(palette.surface, 18));
        background.addState(new int[]{}, rounded(primary ? palette.accent : palette.surface, 18));
        button.setBackground(background);
        button.setMinHeight(dp(48));
        button.setPadding(dp(10), 0, dp(10), 0);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    @Override
    public void onBackPressed() {
        if (screen != 0) navigateUp();
        else super.onBackPressed();
    }

    private void navigateUp() {
        if (screen == ABOUT) showSettings();
        else showHome();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt("activeScreen", screen);
        if (selectedUri != null) state.putString("selectedUri", selectedUri.toString());
        if (sourceName != null) state.putString("sourceName", sourceName);
        if (rawBytes != null) state.putLong("rawBytes", rawBytes);
        if (compressedBytes != null) state.putLong("compressedBytes", compressedBytes);
        state.putInt("gridChoice", gridChoice);
        state.putInt("reserveChoice", reserveChoice);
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

    private void createDemoFile() {
        if (OutputFolder.selected(this) == null) {
            chooseOutputFolder(PICK_DEMO_FOLDER);
            return;
        }
        loadSource(this::writeDemoFile, true);
    }

    private Uri writeDemoFile() throws IOException {
        String text = "CryptoQR – Beispieldatei\n"
                + "Erstellt mit CryptoQR " + appVersion() + "\n\n"
                + "Versionshinweise\n"
                + "0.7.0 – QR-Schild und Dunkelmodus.\n"
                + "0.6.1 – demo.txt als Quelldatei.\n"
                + "0.6.0 – A4-Vorschau mit sechs Rastern.\n\n"
                + "Zum Testen ein QR-PDF mit eigenem Kennwort erstellen. "
                + "Unter „Entschlüsseln“ das PDF auswählen und das Kennwort eingeben. "
                + "Die wiederhergestellte Textdatei enthält wieder diesen Text.\n";
        OutputFolder.CreatedFile target = OutputFolder.create(this, "demo.txt", "text/plain");
        try (OutputStream output = getContentResolver().openOutputStream(target.uri, "wt")) {
            if (output == null) throw new IOException("Demo-Datei nicht beschreibbar");
            output.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException error) {
            OutputFolder.delete(this, target.uri);
            throw error;
        }
        return target.uri;
    }

    private void createEncryptedPdf() {
        if (selectedUri == null || compressedBytes == null) return;
        if (!requireOutputFolder()) return;
        PrintGrid grid = (PrintGrid) gridPicker.getSelectedItem();
        int parity = reserve.getSelectedItemPosition();
        int pageCount = PageEstimator.planNamed(compressedBytes,
                CqrArchive.fileNameByteLength(sourceName), grid, parity).pages;
        if (pageCount > 50) {
            new AlertDialog.Builder(this).setTitle("Zu viele Druckseiten")
                    .setMessage(pageCount + " Seiten wären nötig. Dieses Testprofil ist auf 50 Seiten begrenzt.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        Uri source = selectedUri;
        String originalName = sourceName;
        showPasswordDialog("QR-PDF verschlüsseln", true, password -> {
            exportEncryptedPdf.setEnabled(false);
            worker.execute(() -> {
                byte[] input = null;
                byte[] archive = null;
                OutputFolder.CreatedFile target = null;
                try {
                    input = readLimited(source, CqrArchive.MAX_INPUT);
                    archive = CqrArchive.encryptNamed(input, originalName, password);
                    target = OutputFolder.create(this, "CryptoQR-CQR2.pdf", "application/pdf");
                    try (OutputStream output = getContentResolver().openOutputStream(target.uri, "wt")) {
                        if (output == null) throw new IOException("PDF-Ziel nicht beschreibbar");
                        DemoPdfWriter.writeEncrypted(archive, grid, parity, output);
                    }
                    String savedName = target.name;
                    runOnUiThread(() -> Toast.makeText(this,
                            savedName + " gespeichert", Toast.LENGTH_LONG).show());
                } catch (Exception error) {
                    if (target != null) OutputFolder.delete(this, target.uri);
                    DiagnosticLog.recordException("PDF_EXPORT_ERROR", error);
                    runOnUiThread(() -> new AlertDialog.Builder(this)
                            .setTitle("PDF konnte nicht gespeichert werden")
                            .setMessage(error.getMessage()).setPositiveButton("OK", null).show());
                } finally {
                    Arrays.fill(password, '\0');
                    if (input != null) Arrays.fill(input, (byte) 0);
                    if (archive != null) Arrays.fill(archive, (byte) 0);
                    runOnUiThread(() -> exportEncryptedPdf.setEnabled(true));
                }
            });
        });
    }

    private void unlockReadyQr() {
        if (readyArchive == null) return;
        if (!requireOutputFolder()) return;
        showPasswordDialog("QR-Archiv entschlüsseln", false, password -> {
            byte[] archive = readyArchive;
            worker.execute(() -> decryptAndSave(archive, password));
        });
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
                    + "trotz Argon2id erraten werden.", 14, false, palette.muted);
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
        if (!requireOutputFolder()) return;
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
        if (!requireOutputFolder()) return;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        pick.putExtra(Intent.EXTRA_MIME_TYPES,
                new String[]{"application/pdf", "image/*", "text/plain"});
        pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(pick, PICK_QR_FILES);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        DiagnosticLog.record("ACTIVITY_RESULT request=" + requestCode
                + " result=" + resultCode + " screen=" + screen);
        if (requestCode == PICK_FILE && (screen != 1 || state == null || preview == null
                || exportEncryptedPdf == null)) {
            DiagnosticLog.record("RESTORE_ENCRYPT_SCREEN_FOR_RESULT");
            showEncrypt();
        }
        if (requestCode == PICK_OUTPUT_FOLDER || requestCode == PICK_DEMO_FOLDER) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri tree = data.getData();
                int grant = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try {
                    int needed = Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                    if ((grant & needed) != needed) {
                        throw new SecurityException("Lese- und Schreibzugriff fehlen");
                    }
                    getContentResolver().takePersistableUriPermission(tree, grant);
                    DiagnosticLog.useFolder(this, tree);
                    OutputFolder.remember(this, tree);
                    if (requestCode == PICK_DEMO_FOLDER) {
                        if (screen != 1) showEncrypt();
                        createDemoFile();
                    } else {
                        if (screen == SETTINGS) showSettings();
                        Toast.makeText(this, "Speicherordner geprüft und gespeichert",
                                Toast.LENGTH_LONG).show();
                    }
                } catch (Exception error) {
                    DiagnosticLog.recordException("OUTPUT_FOLDER_ERROR", error);
                    new AlertDialog.Builder(this).setTitle("Ordner nicht beschreibbar")
                            .setMessage(error.getMessage()).setPositiveButton("OK", null).show();
                }
            }
            return;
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
                if (!uris.isEmpty()) importQrFiles(uris);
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
        loadSource(() -> uri, false);
    }

    private void loadSource(Callable<Uri> source, boolean demoFile) {
        if (loadingSource) return;
        loadingSource = true;
        pickSourceButton.setEnabled(false);
        demoSourceButton.setEnabled(false);
        updatePages();
        state.setText(demoFile ? "demo.txt wird erzeugt …" : "Datei wird lokal geprüft …");
        worker.execute(() -> {
            DiagnosticLog.record("PICK_FILE_WORKER_START");
            try {
                Uri uri = source.call();
                String originalName = readDisplayName(uri);
                CqrArchive.fileNameByteLength(originalName);
                DiagnosticLog.record("PICK_FILE_NAME_VALIDATED");
                long size;
                long originalSize;
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new IOException("Datei nicht lesbar");
                    DiagnosticLog.record("PICK_FILE_STREAM_OPENED");
                    CountingInputStream tracked = new CountingInputStream(input);
                    size = CompressionSizer.count(tracked);
                    originalSize = tracked.count;
                }
                DiagnosticLog.record("PICK_FILE_COMPRESSED original_bytes=" + originalSize
                        + " zlib_bytes=" + size);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    try {
                        DiagnosticLog.record("PICK_FILE_UI_UPDATE_START screen=" + screen);
                        compressedBytes = size;
                        rawBytes = originalSize;
                        selectedUri = uri;
                        sourceName = originalName;
                        state.setText(originalName);
                        DiagnosticLog.record("PICK_FILE_UI_UPDATE_DONE");
                        if (demoFile && screen == 1) Toast.makeText(this,
                                originalName + " erstellt und ausgewählt", Toast.LENGTH_SHORT).show();
                    } catch (RuntimeException error) {
                        DiagnosticLog.recordException("PICK_FILE_UI_ERROR", error);
                        if (state != null) state.setText("Datei konnte nicht angezeigt werden");
                        Toast.makeText(this, "Dateivorschau fehlgeschlagen", Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception error) {
                DiagnosticLog.recordException(demoFile ? "DEMO_FILE_ERROR" : "PICK_FILE_WORKER_ERROR", error);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    state.setText(sourceName == null ? "Noch keine Datei gewählt" : sourceName);
                    if (screen == 1) new AlertDialog.Builder(this)
                            .setTitle(demoFile ? "Demo-Datei konnte nicht vorbereitet werden"
                                    : "Datei konnte nicht gelesen werden")
                            .setMessage(error.getMessage()).setPositiveButton("OK", null).show();
                });
            } finally {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    loadingSource = false;
                    pickSourceButton.setEnabled(true);
                    demoSourceButton.setEnabled(true);
                    updatePages();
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

    private void decryptAndSave(byte[] archive, char[] password) {
        byte[] restored = null;
        OutputFolder.CreatedFile target = null;
        try {
            CqrArchive.RestoredFile result = CqrArchive.decryptFile(archive, password);
            restored = result.bytes;
            String name = result.name != null ? result.name : RestoredFileType.name(restored);
            target = OutputFolder.create(this, name, mimeForName(name));
            try (OutputStream output = getContentResolver().openOutputStream(target.uri, "wt")) {
                if (output == null) throw new IOException("Zieldatei nicht beschreibbar");
                output.write(restored);
            }
            String savedName = target.name;
            runOnUiThread(() -> {
                if (scanState != null) scanState.setText("Gespeichert: " + savedName);
                Toast.makeText(this, savedName + " gespeichert", Toast.LENGTH_LONG).show();
            });
        } catch (Exception error) {
            if (target != null) OutputFolder.delete(this, target.uri);
            DiagnosticLog.recordException("RESTORE_ERROR", error);
            runOnUiThread(() -> {
                if (scanState != null) scanState.setText("Wiederherstellung fehlgeschlagen");
                new AlertDialog.Builder(this).setTitle("Wiederherstellung fehlgeschlagen")
                        .setMessage(error.getMessage()).setPositiveButton("OK", null).show();
            });
        } finally {
            if (restored != null) Arrays.fill(restored, (byte) 0);
            Arrays.fill(password, '\0');
        }
    }

    private void importQrFiles(List<Uri> uris) {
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
                        clearScan();
                        DiagnosticLog.record("QR_FILE_IMPORT_NEW_SESSION frames=" + validFrames.size());
                        for (String frame : validFrames) addScannedFrame(frame, false);
                        if (readyArchive != null) unlockReadyQr();
                        Toast.makeText(this, cqr.collected() + " QR-Codes aus Datei übernommen",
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
            }
        });
    }

    private void addDemoFrame(String frame) throws Exception {
        String text = demo.add(frame);
        scanState.setText(demo.collected() + " von " + demo.total() + " Blöcken gelesen");
        if (text != null) {
            restoredText.setText(text);
            restoredText.setVisibility(View.VISIBLE);
            scanState.setText("Vollständig: Originaltext und Prüfsumme stimmen");
        }
    }

    private void addScannedFrame(String frame) throws Exception {
        addScannedFrame(frame, true);
    }

    private void addScannedFrame(String frame, boolean autoUnlock) throws Exception {
        if (frame.startsWith("CQR1") || frame.startsWith("CQR2")) {
            if (readyArchive != null) return;
            byte[] archive = cqr.add(frame);
            knownScanKeys.add(frame.substring(0, 43));
            scanState.setText(cqr.collected() + " von " + cqr.total() + " Codes gelesen");
            if (archive != null) {
                readyArchive = archive;
                scanState.setText("QR-Blöcke vollständig; Kennwort zur Echtheitsprüfung nötig");
                unlockQr.setVisibility(View.VISIBLE);
                if (autoUnlock) unlockReadyQr();
            }
        } else {
            addDemoFrame(frame);
            knownScanKeys.add(frame.substring(0, 43));
        }
    }

    private void updatePages() {
        PrintGrid grid = (PrintGrid) gridPicker.getSelectedItem();
        int reserveCount = reserve.getSelectedItemPosition();
        if (grid == null || reserveCount < 0) return;
        gridChoice = grid.ordinal();
        reserveChoice = reserveCount;
        PageEstimator.Plan plan = null;
        String error = null;
        if (compressedBytes != null && sourceName != null) {
            try {
                plan = PageEstimator.planNamed(compressedBytes,
                        CqrArchive.fileNameByteLength(sourceName), grid, reserveCount);
                if (rawBytes != null && rawBytes > CqrArchive.MAX_INPUT) {
                    error = "Datei zu groß";
                } else if (plan.pages > 50) {
                    error = "Maximal 50 Druckseiten";
                }
            } catch (IllegalArgumentException | ArithmeticException invalidSize) {
                error = "Datei zu groß";
            }
        }
        preview.showLayout(grid, plan, error);
        exportEncryptedPdf.setEnabled(!loadingSource && plan != null && error == null);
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
        if (removeSystemBack != null) removeSystemBack.run();
        worker.shutdownNow();
        super.onDestroy();
    }
}
