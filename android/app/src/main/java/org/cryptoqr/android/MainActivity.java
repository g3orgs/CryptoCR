package org.cryptoqr.android;

import org.cryptoqr.core.CompressionSizer;
import org.cryptoqr.core.CqrArchive;
import org.cryptoqr.core.CqrCollector;
import org.cryptoqr.core.DemoCollector;
import org.cryptoqr.core.PageEstimator;
import org.cryptoqr.core.PrintGrid;
import org.cryptoqr.core.RestoredFileType;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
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
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.text.util.Linkify;

import org.json.JSONException;

import java.io.InputStream;
import java.io.ByteArrayInputStream;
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
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Local encrypted QR-PDF export and archive recovery workflow. */
public final class MainActivity extends Activity {
    private AppTheme palette;
    private static final int PICK_FILE = 1;
    private static final int PICK_QR_FILES = 3;
    private static final int REQUEST_CAMERA = 4;
    private static final int LIVE_SCAN = 10;
    private static final int PICK_OUTPUT_FOLDER = 11;
    private static final int PICK_DEMO_FOLDER = 12;
    private static final int PICK_TEXT_EXPORT_FOLDER = 13;
    private static final int PICK_RESTORE_FOLDER = 14;
    private Button editSourceButton, showTextButton;
    private String sourceText, decryptedText;
    private PlaintextExport activeExport;
    private CqrArchive.RestoredFile pendingFile;
    private AlertDialog editorDialog, resultDialog;

    // Keep plaintext in process memory across rotation. Never put it in a Bundle.
    private static final class RetainedText {
        String source, result, draft;
        boolean resultOpen;
        byte[] archive;
        PlaintextExport export;
        CqrArchive.RestoredFile file;
    }

    private static final int SETTINGS = 3;
    private static final int ABOUT = 4;
    private static final int LICENSES = 5;
    private static final int LICENSE_TEXT = 6;
    private String licenseComponent;
    private int licenseListOffset;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final LinkedHashSet<CqrArchive.Password> passwordJobs = new LinkedHashSet<>();
    private PasswordPrompt passwordPrompt;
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
    private int scanRevision;
    private TextView restoredText;
    private Button exportEncryptedPdf;
    private Button unlockQr;
    private Button scanCamera, importCodes, clearCodes;
    private final OperationFeedback encryptFeedback = new OperationFeedback();
    private final OperationFeedback decryptFeedback = new OperationFeedback();
    private Uri selectedUri;
    private String sourceName;
    private byte[] readyArchive;
    private int screen;
    private Runnable removeSystemBack;
    private int gridChoice = PrintGrid.TWO_BY_FOUR.ordinal();
    private int reserveChoice = 1;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.attach(base));
    }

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
            encryptFeedback.restore(savedInstanceState, "encryptFeedback");
            decryptFeedback.restore(savedInstanceState, "decryptFeedback");
            screen = savedInstanceState.getInt("activeScreen", 0);
            licenseComponent = savedInstanceState.getString("licenseComponent");
            licenseListOffset = savedInstanceState.getInt("licenseListOffset");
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

        RetainedText retained = (RetainedText) getLastNonConfigurationInstance();
        if (retained != null) {
            sourceText = retained.source;
            decryptedText = retained.result;
            readyArchive = retained.archive;
            activeExport = retained.export;
            pendingFile = retained.file;
            if (sourceText != null) measureSourceText();
        }
        AppChrome.configureWindow(getWindow(), !palette.dark);
        if (screen == 1) showEncrypt();
        else if (screen == 2) showDecrypt();
        else if (screen == SETTINGS) showSettings();
        else if (screen == ABOUT) showAbout();
        else if (screen == LICENSES) showLicenses();
        else if (screen == LICENSE_TEXT) showLicenseText(licenseComponent);
        else showHome();
        if (activeExport != null) observeExport();
        if (retained != null && screen == 1 && retained.draft != null) editText(retained.draft);
        if (retained != null && screen == 2 && retained.resultOpen && decryptedText != null) showTextResult();
    }

    @Override public Object onRetainNonConfigurationInstance() {
        RetainedText retained = new RetainedText();
        retained.source = sourceText;
        retained.result = resultDialog != null && resultDialog.isShowing()
                ? dialogText(resultDialog) : decryptedText;
        retained.archive = readyArchive;
        retained.export = activeExport;
        retained.file = pendingFile;
        if (editorDialog != null && editorDialog.isShowing()) {
            retained.draft = dialogText(editorDialog);
        }
        retained.resultOpen = resultDialog != null && resultDialog.isShowing();
        return retained;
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
            bar.addView(AppChrome.iconButton(this, R.drawable.ic_back, getString(R.string.back), this::navigateUp),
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
        titles.addView(label(getString(R.string.version_label, appVersion()), screen == 0 ? 10 : 11, false, palette.muted));
        bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        if (screen == 0) {
            LinearLayout.LayoutParams switchSize = new LinearLayout.LayoutParams(touch, touch);
            switchSize.setMarginEnd(dp(6));
            bar.addView(AppChrome.iconButton(this, palette.dark ? R.drawable.ic_sun : R.drawable.ic_moon,
                    palette.dark ? getString(R.string.theme_light) : getString(R.string.theme_dark),
                    this::toggleTheme), switchSize);
            bar.addView(AppChrome.iconButton(this, R.drawable.ic_settings, getString(R.string.settings),
                    this::showSettings), touch, touch);
        }
        if (removeSystemBack != null) removeSystemBack.run();
        removeSystemBack = screen == 0 ? null : AppChrome.handleSystemBack(this, this::navigateUp);
        content.addView(bar);
        setContentView(content);
        if (screen == 1 || screen == 2) {
            ScrollView scroll = new ScrollView(this);
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(body);
            content.addView(scroll);
            return body;
        }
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
            return getString(R.string.unknown);
        }
    }

    private void showHome() {
        screen = 0;
        LinearLayout content = newPage("CryptoQR");
        addActionCard(content, getString(R.string.encrypt), getString(R.string.encrypt_summary),
                palette.lavender, this::showEncrypt);
        addActionCard(content, getString(R.string.decrypt), getString(R.string.decrypt_summary),
                palette.mint, this::showDecrypt);
    }

    private void showSettings() {
        screen = SETTINGS;
        LinearLayout content = newPage(getString(R.string.settings));
        addStyledButton(content, AppLanguage.label(this), false, 10, () -> AppLanguage.choose(this, this::showSettings));
        TextView folder = label(OutputFolder.label(this), 12, true, palette.accent);
        folder.setSingleLine(true);
        folder.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addWithTopMargin(content, folder, 14);
        addStyledButton(content, getString(R.string.folder_choose), false, 6,
                this::chooseOutputFolder);
        String logName = DiagnosticLog.externalName();
        TextView diagnostic = label(logName == null
                ? getString(R.string.diagnostic_private)
                : getString(R.string.diagnostic_name, logName), 11, false, palette.muted);
        diagnostic.setSingleLine(true);
        diagnostic.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addWithTopMargin(content, diagnostic, 10);
        addStyledButton(content, getString(R.string.diagnostic_share), false, 8, this::shareDiagnosticLog);
        if (!CrashRecorder.last(this).isEmpty()) {
            addStyledButton(content, getString(R.string.crash_last), false, 8,
                    this::showLastCrash);
        }
        addStyledButton(content, getString(R.string.about), false, 12, this::showAbout);
    }

    private void showAbout() {
        screen = ABOUT;
        LinearLayout content = newPage(getString(R.string.about));
        LinearLayout info = card(palette.lavender);
        info.addView(label(getString(R.string.about_heading), 17, true, palette.text));
        addWithTopMargin(info, label(getString(R.string.about_body), 15, false, palette.text), 8);
        addWithTopMargin(content, info, 12);
        addStyledButton(content, getString(R.string.crypto_details), false, 12, this::showCryptoDetails);
        addStyledButton(content, getString(R.string.licenses_title), false, 8, () -> {
            licenseListOffset = 0;
            showLicenses();
        });
    }

    private void showCryptoDetails() {
        String details = getString(R.string.crypto_parameters,
                CqrArchive.SALT_BYTES, CqrArchive.ARGON_VERSION, CqrArchive.MEMORY_KIB / 1024,
                CqrArchive.ITERATIONS, CqrArchive.LANES, CqrArchive.KEY_BYTES, CqrArchive.NONCE_BYTES,
                CqrArchive.HEADER_BYTES, CqrArchive.TAG_BYTES);
        new AlertDialog.Builder(this).setTitle(R.string.crypto_details).setMessage(details)
                .setPositiveButton(R.string.close, null).show();
    }

    private void showLicenses() {
        screen = LICENSES;
        LinearLayout page = newPage(getString(R.string.licenses_title));
        ScrollView scroll = new ScrollView(this);
        scroll.setId(R.id.license_list_scroll);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        addWithTopMargin(list, label(getString(R.string.project_license), 16, true, palette.text), 12);
        addStyledButton(list, "CryptoQR · Apache License 2.0", false, 4, () -> {
            licenseListOffset = scroll.getScrollY();
            showLicenseText(null);
        });
        addWithTopMargin(list, label(getString(R.string.bundled_components), 16, true, palette.text), 16);
        try {
            for (LicenseCatalog.Component entry : LicenseCatalog.bundled(getAssets())) {
                String title = entry.name() + " " + entry.version() + "\n" + entry.license();
                Button item = addStyledButton(list, title, false, 6, () -> {
                    licenseListOffset = scroll.getScrollY();
                    showLicenseText(entry.name());
                });
                item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            }
            scroll.post(() -> scroll.scrollTo(0, licenseListOffset));
        } catch (IOException | JSONException error) {
            addWithTopMargin(list, label(getString(R.string.license_unavailable), 15, false, palette.text), 8);
        }
    }

    private void showLicenseText(String component) {
        screen = LICENSE_TEXT;
        licenseComponent = component;
        LinearLayout page = newPage(getString(R.string.license_text));
        ScrollView scroll = new ScrollView(this);
        scroll.setId(R.id.license_text_scroll);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout detail = new LinearLayout(this);
        detail.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(detail);
        try {
            LicenseCatalog.Component entry = LicenseCatalog.Component.project(appVersion());
            if (component != null) {
                entry = null;
                for (LicenseCatalog.Component candidate : LicenseCatalog.bundled(getAssets())) {
                    if (component.equals(candidate.name())) {
                        entry = candidate;
                        break;
                    }
                }
                if (entry == null) {
                    showLicenses();
                    return;
                }
            }
            addWithTopMargin(detail, label(entry.name() + " " + entry.version(), 18, true, palette.text), 12);
            addWithTopMargin(detail, label(entry.license(), 15, false, palette.text), 4);
            TextView source = label(getString(R.string.license_source, entry.source()), 14, false, palette.text);
            source.setLinkTextColor(palette.accent);
            Linkify.addLinks(source, Linkify.WEB_URLS);
            addWithTopMargin(detail, source, 6);
            for (String filename : entry.files()) {
                if (entry.files().size() > 1) {
                    addWithTopMargin(detail, label(filename, 15, true, palette.text), 16);
                }
                TextView text = label(LicenseCatalog.read(getAssets(), filename), 15, false, palette.text);
                text.setTextIsSelectable(true);
                text.setSaveEnabled(false);
                addWithTopMargin(detail, text, 8);
            }
        } catch (IOException | JSONException error) {
            addWithTopMargin(detail, label(getString(R.string.license_unavailable), 15, false, palette.text), 8);
        }
    }

    private void showLastCrash() {
        TextView report = label(CrashRecorder.last(this), 13, false, palette.text);
        report.setTextIsSelectable(true);
        report.setPadding(dp(16), dp(12), dp(16), dp(12));
        ScrollView reportScroll = new ScrollView(this);
        reportScroll.addView(report);
        new AlertDialog.Builder(this).setTitle(getString(R.string.crash_report))
                .setView(reportScroll).setPositiveButton(getString(R.string.close), null).show();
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
        new AlertDialog.Builder(this).setTitle(getString(R.string.folder_missing))
                .setMessage(getString(R.string.folder_purpose))
                .setNegativeButton(getString(R.string.cancel), null)
                .setPositiveButton(getString(R.string.choose_folder), (dialog, button) -> chooseOutputFolder())
                .show();
        return false;
    }

    private void shareDiagnosticLog() {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, DiagnosticLog.read());
        try {
            startActivity(Intent.createChooser(share, getString(R.string.share_title)));
        } catch (RuntimeException error) {
            Toast.makeText(this, getString(R.string.share_unavailable), Toast.LENGTH_LONG).show();
        }
    }

    private void showEncrypt() {
        screen = 1;
        LinearLayout content = newPage(getString(R.string.encrypt));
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
        state = label(sourceLabel(),
                14, false, palette.text);
        state.setSingleLine(true);
        state.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addWithTopMargin(form, state, 6);
        LinearLayout sourceActions = new LinearLayout(this);
        pickSourceButton = styledButton(getString(R.string.select_file), false, this::pickFile);
        demoSourceButton = styledButton(getString(R.string.create_demo), false, this::createDemoFile);
        pickSourceButton.setEnabled(!loadingSource);
        demoSourceButton.setEnabled(!loadingSource);
        sourceActions.addView(pickSourceButton, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams demoParams = new LinearLayout.LayoutParams(0, -2, 1);
        demoParams.setMarginStart(dp(6));
        sourceActions.addView(demoSourceButton, demoParams);
        addWithTopMargin(form, sourceActions, 4);

        editSourceButton = addStyledButton(form, getString(R.string.text_input), false, 4,
                () -> editText(sourceText == null ? "" : sourceText));
        LinearLayout options = new LinearLayout(this);
        gridPicker = printOption(options, getString(R.string.print_grid), PrintGrid.values(), gridChoice);
        reserve = printOption(options, getString(R.string.redundancy), getResources().getStringArray(R.array.reserve_labels), reserveChoice);
        addWithTopMargin(form, options, 8);

        preview = new PrintPreview(this);
        addWithTopMargin(proof, preview, 6);
        exportEncryptedPdf = addStyledButton(proof,
                getString(R.string.export_button), true, 8, this::createEncryptedPdf);
        encryptFeedback.attach(content, palette);
        gridPicker.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));
        reserve.setOnItemSelectedListener(new SimpleItemSelectedListener(this::updatePages));
        updatePages();
    }

    private String sourceLabel() {
        if (sourceText != null) return getString(R.string.text_source);
        return sourceName == null ? getString(R.string.no_file) : sourceName;
    }

    private void editText(String draft) {
        editorDialog = TextWindow.edit(this, draft, value -> {
            sourceText = value;
            sourceName = null;
            selectedUri = null;
            measureSourceText();
            encryptFeedback.clear();
            state.setText(sourceLabel());
            updatePages();
        });
        editorDialog.setOnDismissListener(d -> editorDialog = null);
    }

    private void measureSourceText() {
        byte[] bytes = sourceText.getBytes(StandardCharsets.UTF_8);
        rawBytes = (long) bytes.length;
        try {
            compressedBytes = CompressionSizer.count(new ByteArrayInputStream(bytes));
        } catch (IOException error) {
            compressedBytes = null;
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    private PageEstimator.Plan printPlan(PrintGrid grid, int count) {
        return sourceText != null ? PageEstimator.planText(compressedBytes, grid, count)
                : PageEstimator.planNamed(compressedBytes, CqrArchive.fileNameByteLength(sourceName), grid, count);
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
        LinearLayout content = newPage(getString(R.string.decrypt));
        scanCamera = addStyledButton(content, getString(R.string.live_scan), true, 8,
                this::startCameraScan);
        importCodes = addStyledButton(content, getString(R.string.choose_qr), false, 8, this::pickQrFiles);

        LinearLayout progress = card(palette.mint);
        progress.addView(label(getString(R.string.scanned_codes), 11, true, palette.accent));
        String scanSummary = getString(R.string.no_codes);
        if (readyArchive != null) scanSummary = getString(R.string.scan_complete);
        else if (cqr.collected() > 0) scanSummary = getString(R.string.codes_read, cqr.collected(), cqr.total());
        else if (demo.collected() > 0) scanSummary = getString(R.string.blocks_read, demo.collected(), demo.total());
        scanState = label(scanSummary, 20, true, palette.text);
        addWithTopMargin(progress, scanState, 3);
        addWithTopMargin(content, progress, 10);
        unlockQr = addStyledButton(content, getString(R.string.unlock_button), true,
                8, this::unlockReadyQr);
        unlockQr.setVisibility(readyArchive == null ? View.GONE : View.VISIBLE);
        decryptFeedback.attach(content, palette);
        restoredText = label("", 13, false, palette.text);
        restoredText.setMaxLines(2);
        restoredText.setEllipsize(TextUtils.TruncateAt.END);
        restoredText.setTextIsSelectable(true);
        restoredText.setVisibility(View.GONE);
        restoredText.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(getString(R.string.restored_demo_title))
                .setMessage(restoredText.getText()).setPositiveButton(getString(R.string.close), null).show());
        addWithTopMargin(content, restoredText, 8);
        showTextButton = addStyledButton(content, getString(R.string.text_result), false, 8, this::showTextResult);
        showTextButton.setVisibility(decryptedText == null ? View.GONE : View.VISIBLE);
        clearCodes = addStyledButton(content, getString(R.string.scan_clear), false, 8, this::clearScan);
        updateDecryptButtons();
    }

    private void clearScan() {
        scanRevision++;
        decryptedText = null;
        showTextButton.setVisibility(View.GONE);
        decryptFeedback.clear();
        demo.clear();
        cqr.clear();
        knownScanKeys.clear();
        readyArchive = null;
        scanState.setText(getString(R.string.no_codes));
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
        if (screen == 1 && sourceText != null) {
            sourceText = null;
            compressedBytes = null;
            rawBytes = null;
            encryptFeedback.clear();
        }
        if (screen == 2) {
            scanRevision++;
            decryptedText = null;
        }
        clearPasswords();
        if (screen == LICENSE_TEXT) showLicenses();
        else if (screen == LICENSES) showAbout();
        else if (screen == ABOUT) showSettings();
        else showHome();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt("activeScreen", screen);
        state.putString("licenseComponent", licenseComponent);
        ScrollView licenseList = findViewById(R.id.license_list_scroll);
        state.putInt("licenseListOffset", licenseList == null ? licenseListOffset : licenseList.getScrollY());
        encryptFeedback.save(state, "encryptFeedback");
        decryptFeedback.save(state, "decryptFeedback");
        if (selectedUri != null) state.putString("selectedUri", selectedUri.toString());
        if (sourceName != null) state.putString("sourceName", sourceName);
        if (selectedUri != null && rawBytes != null) state.putLong("rawBytes", rawBytes);
        if (selectedUri != null && compressedBytes != null) state.putLong("compressedBytes", compressedBytes);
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
        String text = getString(R.string.demo_contents, appVersion());
        OutputFolder.CreatedFile target = OutputFolder.create(this, "demo.txt", "text/plain");
        try (OutputStream output = getContentResolver().openOutputStream(target.uri, "wt")) {
            if (output == null) throw new IOException(getString(R.string.demo_not_writable));
            output.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException error) {
            OutputFolder.delete(this, target.uri);
            throw error;
        }
        return target.uri;
    }

    private void createEncryptedPdf() {
        if ((selectedUri == null && sourceText == null) || compressedBytes == null || encryptFeedback.busy()) return;
        if (!requireOutputFolder()) return;
        PrintGrid grid = (PrintGrid) gridPicker.getSelectedItem();
        int parity = reserve.getSelectedItemPosition();
        int pageCount = printPlan(grid, parity).pages;
        if (pageCount > PageEstimator.MAX_PAGES) {
            encryptFeedback.error(R.string.feedback_page_limit);
            return;
        }
        Uri source = selectedUri;
        String originalName = sourceName;
        String text = sourceText;
        showPasswordDialog(getString(R.string.feedback_encrypt_password), true, password -> {
            int ticket = encryptFeedback.start(R.string.feedback_encrypting);
            updatePages();
            runWithPassword(password, secret -> {
                byte[] input = null;
                byte[] archive = null;
                OutputFolder.CreatedFile target = null;
                CryptoFailure.Stage stage = CryptoFailure.Stage.READ;
                try {
                    input = text == null ? readLimited(source, CqrArchive.MAX_INPUT) : text.getBytes(StandardCharsets.UTF_8);
                    stage = CryptoFailure.Stage.ENCRYPT;
                    archive = text == null ? CqrArchive.encryptNamed(input, originalName, secret)
                            : CqrArchive.encryptText(input, secret);
                    secret.checkActive();
                    stage = CryptoFailure.Stage.WRITE;
                    target = OutputFolder.create(this, "CryptoQR-CQR2.pdf", "application/pdf");
                    try (OutputStream output = getContentResolver().openOutputStream(target.uri, "wt")) {
                        if (output == null) throw new IOException();
                        DemoPdfWriter.writeEncrypted(MainActivity.this, archive, grid, parity, output);
                    }
                    String path = target.location(this);
                    secret.finish();
                    runOnUiThread(() -> {
                        encryptFeedback.success(ticket, text == null ? R.string.feedback_encrypted : R.string.text_pdf_saved, path);
                        if (screen == 1) updatePages();
                    });
                } catch (CancellationException canceled) {
                    if (target != null) OutputFolder.delete(this, target.uri);
                } catch (Exception error) {
                    if (target != null) OutputFolder.delete(this, target.uri);
                    DiagnosticLog.recordException("PDF_EXPORT_ERROR", error);
                    int reason = CryptoFailure.message(error, stage, true);
                    runOnUiThread(() -> {
                        encryptFeedback.error(ticket, reason);
                        if (screen == 1) updatePages();
                    });
                } finally {
                    if (input != null) Arrays.fill(input, (byte) 0);
                    if (archive != null) Arrays.fill(archive, (byte) 0);
                }
            });
        });
    }

    private void unlockReadyQr() {
        if (readyArchive == null || decryptFeedback.busy()) return;
        byte[] archive = readyArchive;
        showPasswordDialog(getString(R.string.feedback_decrypt_password), false, password -> {
            int ticket = decryptFeedback.start(R.string.feedback_decrypting);
            updateDecryptButtons();
            runWithPassword(password, secret -> decryptAndSave(archive, secret, ticket));
        });
    }

    private void interruptCryptoFeedback() {
        encryptFeedback.interrupt();
        decryptFeedback.interrupt();
        if (screen == 1 && exportEncryptedPdf != null) updatePages();
        if (screen == 2 && unlockQr != null) updateDecryptButtons();
    }

    private void updateDecryptButtons() {
        boolean enabled = !decryptFeedback.busy();
        scanCamera.setEnabled(enabled);
        importCodes.setEnabled(enabled);
        unlockQr.setEnabled(enabled);
        clearCodes.setEnabled(enabled);
        showTextButton.setEnabled(enabled);
    }

    private void showPasswordDialog(String title, boolean confirm, Consumer<CqrArchive.Password> accepted) {
        if (isFinishing() || isDestroyed() || screen != (confirm ? 1 : 2)) return;
        if (passwordPrompt != null) passwordPrompt.dismiss();
        passwordPrompt = new PasswordPrompt(this, title, confirm, accepted, closed -> {
            if (passwordPrompt == closed) passwordPrompt = null;
        });
        passwordPrompt.show();
    }

    private void runWithPassword(CqrArchive.Password password, Consumer<CqrArchive.Password> work) {
        synchronized (passwordJobs) {
            passwordJobs.add(password);
        }
        try {
            worker.execute(() -> {
                try {
                    password.checkActive();
                    work.accept(password);
                } catch (CancellationException ignored) {
                    // The activity already cleared the password and reported cancellation.
                } finally {
                    forgetPassword(password);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException stopped) {
            forgetPassword(password);
            interruptCryptoFeedback();
        }
    }

    private void forgetPassword(CqrArchive.Password password) {
        password.close();
        synchronized (passwordJobs) {
            passwordJobs.remove(password);
        }
    }

    private void clearPasswords() {
        if (passwordPrompt != null) {
            passwordPrompt.dismiss();
            passwordPrompt = null;
        }
        boolean interrupted = false;
        synchronized (passwordJobs) {
            for (CqrArchive.Password password : passwordJobs) interrupted |= password.cancel();
            passwordJobs.clear();
        }
        if (interrupted) interruptCryptoFeedback();
    }

    private void startCameraScan() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            decryptFeedback.error(R.string.camera_missing);
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA);
            return;
        }
        try {
            scanRevision++;
            Intent scan = new Intent(this, ContinuousScanActivity.class);
            scan.putStringArrayListExtra(ContinuousScanActivity.EXTRA_KNOWN_KEYS,
                    new ArrayList<>(knownScanKeys));
            startActivityForResult(scan, LIVE_SCAN);
        } catch (RuntimeException error) {
            decryptFeedback.error(R.string.camera_start_failed);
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
                decryptFeedback.error(R.string.camera_denied);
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
        if (requestCode == PICK_RESTORE_FOLDER && (resultCode != RESULT_OK || data == null || data.getData() == null)) {
            discardPendingFile();
            return;
        }
        if (requestCode == PICK_OUTPUT_FOLDER || requestCode == PICK_DEMO_FOLDER
                || requestCode == PICK_TEXT_EXPORT_FOLDER || requestCode == PICK_RESTORE_FOLDER) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri tree = data.getData();
                int grant = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try {
                    int needed = Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                    if ((grant & needed) != needed) {
                        throw new SecurityException(getString(R.string.folder_grant_missing));
                    }
                    getContentResolver().takePersistableUriPermission(tree, grant);
                    DiagnosticLog.useFolder(this, tree);
                    OutputFolder.remember(this, tree);
                    if (requestCode == PICK_DEMO_FOLDER) {
                        if (screen != 1) showEncrypt();
                        createDemoFile();
                    } else if (requestCode == PICK_TEXT_EXPORT_FOLDER && screen == 2) {
                        if (decryptedText != null) exportResultText();
                        else decryptFeedback.error(R.string.text_rescan);
                    } else if (requestCode == PICK_RESTORE_FOLDER && screen == 2) {
                        if (pendingFile != null) {
                            CqrArchive.RestoredFile file = pendingFile;
                            pendingFile = null;
                            String name = file.name != null ? file.name : RestoredFileType.name(file.bytes);
                            savePlaintext(file.bytes, name, mimeForName(name), R.string.feedback_decrypted);
                        } else decryptFeedback.error(R.string.text_rescan);
                    } else {
                        if (screen == SETTINGS) showSettings();
                        Toast.makeText(this, getString(R.string.folder_saved),
                                Toast.LENGTH_LONG).show();
                    }
                } catch (Exception error) {
                    discardPendingFile();
                    DiagnosticLog.recordException("OUTPUT_FOLDER_ERROR", error);
                    new AlertDialog.Builder(this).setTitle(R.string.folder_not_writable)
                            .setMessage(error instanceof SecurityException ? R.string.feedback_no_write_access
                                    : R.string.feedback_storage_error)
                            .setPositiveButton(android.R.string.ok, null).show();
                }
            }
            return;
        }
        if (requestCode == LIVE_SCAN) {
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> scans = data.getStringArrayListExtra(
                        ContinuousScanActivity.EXTRA_FRAMES);
                if (scans != null) {
                    for (String frame : scans) {
                        try {
                            addScannedFrame(frame);
                        } catch (Exception error) {
                            DiagnosticLog.recordException("SCAN_FRAME_ERROR", error);
                            decryptFeedback.error(R.string.import_invalid);
                        }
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
        if (loadingSource || encryptFeedback.busy()) return;
        encryptFeedback.clear();
        loadingSource = true;
        pickSourceButton.setEnabled(false);
        demoSourceButton.setEnabled(false);
        updatePages();
        state.setText(demoFile ? getString(R.string.creating_demo) : getString(R.string.checking_file));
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
                    if (input == null) throw new IOException(getString(R.string.file_unreadable));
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
                        sourceText = null;
                        selectedUri = uri;
                        sourceName = originalName;
                        state.setText(originalName);
                        DiagnosticLog.record("PICK_FILE_UI_UPDATE_DONE");
                        if (demoFile && screen == 1) encryptFeedback.success(R.string.created_selected, originalName);
                    } catch (RuntimeException error) {
                        DiagnosticLog.recordException("PICK_FILE_UI_ERROR", error);
                        if (state != null) state.setText(getString(R.string.file_display_error));
                        if (screen == 1) encryptFeedback.error(R.string.preview_error);
                    }
                });
            } catch (Exception error) {
                DiagnosticLog.recordException(demoFile ? "DEMO_FILE_ERROR" : "PICK_FILE_WORKER_ERROR", error);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    state.setText(sourceLabel());
                    if (screen == 1) {
                        encryptFeedback.error(demoFile ? R.string.demo_prepare_error
                                : error instanceof IllegalArgumentException ? R.string.source_name_invalid
                                : R.string.file_unreadable);
                    }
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
            if (input == null) throw new IOException(getString(R.string.file_unreadable));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > maximum) {
                    throw new CryptoFailure.InputLimitException();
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
        throw new IllegalArgumentException(getString(R.string.name_unavailable));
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

    private void decryptAndSave(byte[] archive, CqrArchive.Password secret, int ticket) {
        byte[] restored = null;
        OutputFolder.CreatedFile target = null;
        CryptoFailure.Stage stage = CryptoFailure.Stage.DECRYPT;
        try {
            CqrArchive.RestoredFile result = CqrArchive.decryptFile(archive, secret);
            restored = result.bytes;
            secret.checkActive();
            if (result.isText) {
                String text = new String(restored, StandardCharsets.UTF_8);
                secret.finish();
                runOnUiThread(() -> {
                    if (screen != 2 || isDestroyed() || isFinishing() || readyArchive != archive) return;
                    decryptedText = text;
                    decryptFeedback.success(ticket, R.string.text_verified, null);
                    updateDecryptButtons();
                    showTextButton.setVisibility(View.VISIBLE);
                    showTextResult();
                });
                return;
            }
            if (OutputFolder.selected(this) == null) {
                secret.finish();
                restored = null; // The folder picker now owns these bytes.

                runOnUiThread(() -> {
                    if (screen != 2 || isDestroyed() || isFinishing() || readyArchive != archive) {
                        Arrays.fill(result.bytes, (byte) 0);
                        return;
                    }
                    pendingFile = result;
                    decryptFeedback.clear();
                    updateDecryptButtons();
                    chooseOutputFolder(PICK_RESTORE_FOLDER);
                });
                return;
            }
            String name = result.name != null ? result.name : RestoredFileType.name(restored);
            stage = CryptoFailure.Stage.WRITE;
            target = OutputFolder.create(this, name, mimeForName(name));
            try (OutputStream output = getContentResolver().openOutputStream(target.uri, "wt")) {
                if (output == null) throw new IOException();
                output.write(restored);
            }
            String path = target.location(this);
            secret.finish();
            runOnUiThread(() -> {
                decryptFeedback.success(ticket, R.string.feedback_decrypted, path);
                if (screen == 2) updateDecryptButtons();
            });
        } catch (CancellationException canceled) {
            if (target != null) OutputFolder.delete(this, target.uri);
        } catch (Exception error) {
            if (target != null) OutputFolder.delete(this, target.uri);
            DiagnosticLog.recordException("RESTORE_ERROR", error);
            int reason = CryptoFailure.message(error, stage, false);
            runOnUiThread(() -> {
                decryptFeedback.error(ticket, reason);
                if (screen == 2) updateDecryptButtons();
            });
        } finally {
            if (restored != null) Arrays.fill(restored, (byte) 0);
        }
    }

    private String dialogText(AlertDialog dialog) {
        android.widget.EditText field = dialog.findViewById(R.id.text_editor);
        return field.getText().toString();
    }

    private void showTextResult() {
        if (decryptedText == null) return;
        resultDialog = TextWindow.result(this, decryptedText, edited -> {
            decryptedText = edited;
            exportResultText();
        });
        resultDialog.setOnDismissListener(d -> {
            if (screen == 2 && decryptedText != null) decryptedText = dialogText((AlertDialog) d);
            resultDialog = null;
        });
    }

    private void exportResultText() {
        if (decryptedText == null || decryptFeedback.busy()) return;
        if (OutputFolder.selected(this) == null) {
            chooseOutputFolder(PICK_TEXT_EXPORT_FOLDER);
            return;
        }
        savePlaintext(decryptedText.getBytes(StandardCharsets.UTF_8), "CryptoQR.txt", "text/plain", R.string.text_exported);
    }

    private void discardPendingFile() {
        if (pendingFile != null) Arrays.fill(pendingFile.bytes, (byte) 0);
        pendingFile = null;
    }

    private void savePlaintext(byte[] bytes, String name, String mime, int successMessage) {
        activeExport = new PlaintextExport(successMessage);
        observeExport();
        activeExport.start(getApplicationContext(), worker, bytes, name, mime);
    }

    private void observeExport() {
        decryptFeedback.start(R.string.plaintext_saving);
        if (screen == 2) updateDecryptButtons();
        activeExport.observe(job -> {
            activeExport = null;
            job.observe(null);
            job.display(decryptFeedback);
            if (screen == 2) updateDecryptButtons();
        });
    }

    private void importQrFiles(List<Uri> uris) {
        clearScan();
        int revision = scanRevision;
        scanState.setText(R.string.import_reading);
        worker.execute(() -> {
            try {
                LinkedHashSet<String> frames = new LinkedHashSet<>();
                for (Uri uri : uris) frames.addAll(QrFileReader.read(getContentResolver(), uri));
                runOnUiThread(() -> {
                    if (scanRevision != revision || screen != 2 || isDestroyed() || isFinishing()) return;
                    if (frames.isEmpty()) {
                        scanState.setText(getString(R.string.import_empty));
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
                        scanState.setText(getString(R.string.import_unrecognized, frames.size()));
                        return;
                    }
                    try {
                        DiagnosticLog.record("QR_FILE_IMPORT_NEW_SESSION frames=" + validFrames.size());
                        for (String frame : validFrames) addScannedFrame(frame, false);
                        if (readyArchive != null) unlockReadyQr();
                    } catch (Exception error) {
                        DiagnosticLog.recordException("QR_IMPORT_FRAME_ERROR", error);
                        clearScan();
                        decryptFeedback.error(R.string.import_invalid);
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (scanRevision != revision || screen != 2 || isDestroyed() || isFinishing()) return;
                    DiagnosticLog.recordException("QR_IMPORT_READ_ERROR", error);
                    scanState.setText(R.string.no_codes);
                    decryptFeedback.error(error instanceof QrFileReader.ReadError
                            ? ((QrFileReader.ReadError) error).messageId : R.string.import_read_error);
                });
            }
        });
    }

    private void addDemoFrame(String frame) throws Exception {
        String text = demo.add(frame);
        scanState.setText(getString(R.string.blocks_read, demo.collected(), demo.total()));
        if (text != null) {
            restoredText.setText(text);
            restoredText.setVisibility(View.VISIBLE);
            scanState.setText(R.string.demo_verified);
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
            scanState.setText(getString(R.string.codes_read, cqr.collected(), cqr.total()));
            if (archive != null) {
                readyArchive = archive;
                scanState.setText(R.string.scan_complete);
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
        if (compressedBytes != null && (sourceText != null || sourceName != null)) {
            try {
                plan = printPlan(grid, reserveCount);
                if (rawBytes != null && rawBytes > CqrArchive.MAX_INPUT) {
                    error = getString(R.string.file_too_large);
                } else if (plan.pages > PageEstimator.MAX_PAGES) {
                    error = getString(R.string.too_many_pages);
                }
            } catch (IllegalArgumentException | ArithmeticException invalidSize) {
                error = getString(R.string.file_too_large);
            }
        }
        preview.showLayout(grid, plan, error);
        boolean editable = !encryptFeedback.busy();
        gridPicker.setEnabled(editable);
        reserve.setEnabled(editable);
        editSourceButton.setEnabled(editable && !loadingSource);
        pickSourceButton.setEnabled(editable && !loadingSource);
        demoSourceButton.setEnabled(editable && !loadingSource);
        exportEncryptedPdf.setEnabled(editable && !loadingSource && plan != null && error == null);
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
    protected void onStop() {
        clearPasswords();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        clearPasswords();
        if (removeSystemBack != null) removeSystemBack.run();
        if (editorDialog != null) editorDialog.dismiss();
        if (resultDialog != null) resultDialog.dismiss();
        if (activeExport != null) activeExport.observe(null);
        if (!isChangingConfigurations()) discardPendingFile();
        // An explicitly requested file write must finish across rotation.
        if (activeExport != null) worker.shutdown();
        else worker.shutdownNow();
        super.onDestroy();
    }
}
