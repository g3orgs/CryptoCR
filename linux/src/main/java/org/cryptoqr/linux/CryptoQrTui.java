package org.cryptoqr.linux;

import com.googlecode.lanterna.SGR;
import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.SimpleTheme;
import com.googlecode.lanterna.gui2.AbstractBorder;
import com.googlecode.lanterna.gui2.BasicWindow;
import com.googlecode.lanterna.gui2.BorderLayout;
import com.googlecode.lanterna.gui2.Borders;
import com.googlecode.lanterna.gui2.Button;
import com.googlecode.lanterna.gui2.Component;
import com.googlecode.lanterna.gui2.DefaultWindowManager;
import com.googlecode.lanterna.gui2.Direction;
import com.googlecode.lanterna.gui2.EmptySpace;
import com.googlecode.lanterna.gui2.GridLayout;
import com.googlecode.lanterna.gui2.Label;
import com.googlecode.lanterna.gui2.LinearLayout;
import com.googlecode.lanterna.gui2.MultiWindowTextGUI;
import com.googlecode.lanterna.gui2.Panel;
import com.googlecode.lanterna.gui2.TextBox;
import com.googlecode.lanterna.gui2.Window;
import com.googlecode.lanterna.gui2.WindowListenerAdapter;
import com.googlecode.lanterna.gui2.dialogs.FileDialog;
import com.googlecode.lanterna.gui2.dialogs.FileDialogBuilder;
import com.googlecode.lanterna.gui2.dialogs.ListSelectDialog;
import com.googlecode.lanterna.gui2.dialogs.ListSelectDialogBuilder;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import com.googlecode.lanterna.terminal.DefaultTerminalFactory;
import org.cryptoqr.core.CompressionSizer;
import org.cryptoqr.core.CqrArchive;
import org.cryptoqr.core.PageEstimator;
import org.cryptoqr.core.PrintGrid;
import org.cryptoqr.core.RestoredFileType;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Logger;

public final class CryptoQrTui {
    private static final String VERSION = System.getProperty("cryptoqr.version", "dev");
    private static final String PROJECT_URL = "https://github.com/g3orgs/CryptoCR";
    private static final TextColor DARK = new TextColor.RGB(16, 25, 37);
    private static final TextColor CYAN = new TextColor.RGB(64, 224, 222);
    private static final TextColor MINT = new TextColor.RGB(103, 226, 145);
    private static final TextColor AMBER = new TextColor.RGB(255, 195, 106);
    private static final List<Page> TABS = List.of(Page.ENCRYPT, Page.RESTORE, Page.SETTINGS);
    private static final List<Logger> PDF_LOGGERS = List.of(
            Logger.getLogger("org.apache.pdfbox"), Logger.getLogger("org.apache.fontbox"));

    private final MultiWindowTextGUI gui;
    private final LinuxPreferences settings;
    private final Path home;
    private final Screen screen;
    private final ArrayDeque<String> diagnostics = new ArrayDeque<>();
    private Page page = Page.HOME;
    private boolean exit;
    private Source source;
    private PrintGrid grid = PrintGrid.TWO_BY_FOUR;
    private int reserve = 1;
    private Path lastPdf;
    private RestoreSession restore = new RestoreSession();
    private String restoredText;

    private enum Page {
        HOME(null, "Start", "Home", ""),
        ENCRYPT(KeyType.F1, "Verschlüsseln", "Encrypt", "Verschl."),
        RESTORE(KeyType.F2, "Wiederherstellen", "Restore", "Wiederh."),
        SETTINGS(KeyType.F3, "Einstellungen", "Settings", "Einst."),
        ABOUT(null, "Über CryptoQR", "About CryptoQR", "");

        final KeyType key;
        final String german;
        final String english;
        final String shortGerman;

        Page(KeyType key, String german, String english, String shortGerman) {
            this.key = key;
            this.german = german;
            this.english = english;
            this.shortGerman = shortGerman;
        }
    }

    private record MenuAction(String label, Runnable task) {}

    private record Source(Path path, String text, long bytes, long compressed, int nameBytes) {}

    @FunctionalInterface
    private interface Job<T> {
        T run(Consumer<String> progress) throws Exception;
    }

    private CryptoQrTui(Screen screen, LinuxPreferences settings, Path home) {
        this.screen = screen;
        this.settings = settings;
        this.home = home;
        this.gui = new MultiWindowTextGUI(screen, new DefaultWindowManager(), new EmptySpace(DARK));
        applyTheme();
    }

    public static void main(String[] args) {
        if (args.length == 1 && "--version".equals(args[0])) {
            System.out.println("CryptoQR " + VERSION);
            return;
        }
        if (args.length == 1 && "--help".equals(args[0])) {
            System.out.println("CryptoQR " + VERSION + "\nRun without arguments in a terminal to start.");
            return;
        }
        if (args.length != 0) {
            System.err.println("CryptoQR: --help");
            System.exit(2);
        }
        if (System.console() == null) {
            System.err.println("CryptoQR bitte im Terminal starten. / Run CryptoQR in a terminal.");
            System.exit(2);
        }
        Path home = Path.of(System.getProperty("user.home"));
        LinuxPreferences settings = new LinuxPreferences(home, System.getenv("XDG_CONFIG_HOME"));
        boolean settingsReadable;
        try {
            settings.load();
            settingsReadable = true;
        } catch (IOException error) {
            settingsReadable = false;
        }
        Locale.setDefault(settings.locale());
        // Console handlers would overwrite the full-screen display while PDFBox loads fonts.
        PDF_LOGGERS.forEach(logger -> logger.setUseParentHandlers(false));
        try (Screen screen = new DefaultTerminalFactory().setForceTextTerminal(true).createScreen()) {
            screen.startScreen();
            CryptoQrTui application = new CryptoQrTui(screen, settings, home);
            if (!settingsReadable) application.error(
                    "Einstellungen konnten nicht gelesen werden",
                    "Could not read settings");
            application.run();
        } catch (IOException error) {
            System.err.println("CryptoQR: Terminal konnte nicht geöffnet werden. / Could not open terminal.");
            System.exit(1);
        }
    }

    private void run() {
        while (!exit) {
            switch (page) {
                case HOME -> home();
                case ENCRYPT -> encrypt();
                case RESTORE -> restore();
                case SETTINGS -> settings();
                case ABOUT -> about();
            }
        }
    }

    private void home() {
        Panel summary = new Panel();
        summary.addComponent(new Label(t("QR-Sicherung auf Papier", "Paper backups with QR codes")));
        summary.addComponent(accent("Offline · CQR1 / CQR2"));
        List<MenuAction> actions = new ArrayList<>();
        for (Page tab : TABS) actions.add(new MenuAction(t(tab.german, tab.english), () -> page = tab));
        actions.add(new MenuAction(t("Beenden", "Quit"), () -> exit = true));
        menu(summary, actions);
    }

    private void encrypt() {
        Panel summary = new Panel();
        Panel inlinePreview = null;
        if (source == null) {
            summary.addComponent(accent(t("Quelle", "Source")));
            summary.addComponent(new Label(t("Datei oder Text auswählen", "Choose a file or enter text")));
        } else {
            String name = source.path == null ? t("Texteingabe", "Entered text")
                    : source.path.getFileName().toString();
            summary.addComponent(new Label(display(name) + "  ·  " + source.bytes + " B"));
            PageEstimator.Plan plan = printPlan();
            Label pageInfo = new Label(String.format(settings.locale(),
                    t("A4  %s  ·  %.1f mm  ·  %d Seite(n)", "A4  %s  ·  %.1f mm  ·  %d page(s)"),
                    grid, grid.millimeters(), plan.pages));
            pageInfo.setForegroundColor(plan.pages > PageEstimator.MAX_PAGES ? warningColor() : successColor());
            summary.addComponent(pageInfo);
            if (plan.pages <= PageEstimator.MAX_PAGES) {
                inlinePreview = new Panel();
                inlinePreview.addComponent(accent(t("A4-Vorschau · Seite 1", "A4 preview · Page 1")));
                inlinePreview.addComponent(new Label(printSheet(plan, 0)).setLabelWidth(null));
                summary.addComponent(inlinePreview);
            }
        }
        List<MenuAction> actions = new ArrayList<>();
        actions.add(new MenuAction(t("Datei auswählen", "Choose file"), this::selectSource));
        actions.add(new MenuAction(t("Text eingeben", "Enter text"), this::editSource));
        actions.add(new MenuAction(t("Text aus Zwischenablage", "Use clipboard text"), this::selectClipboard));
        actions.add(new MenuAction(t("demo.txt erzeugen", "Create demo.txt"), this::createDemo));
        actions.add(new MenuAction(t("A4-Raster", "A4 grid") + "  " + grid, this::chooseGrid));
        actions.add(new MenuAction(t("Ausfallschutz", "Redundancy") + "  " + reserve, this::chooseReserve));
        if (source != null) {
            actions.add(new MenuAction(t("Druckvorschau", "Print preview"), this::printPreview));
            actions.add(new MenuAction(t("Verschlüsseltes QR-PDF erstellen", "Create encrypted QR PDF"),
                    this::encryptPdf));
        }
        if (lastPdf != null) actions.add(new MenuAction(t("Letztes PDF öffnen", "Open last PDF"),
                () -> openPdf(lastPdf)));
        menu(summary, actions, inlinePreview);
    }

    private void selectSource() {
        Path path = chooseFile(t("Datei auswählen", "Choose file"), Path.of("").toAbsolutePath());
        if (path != null) loadSource(path, null);
    }

    private void editSource() {
        String draft = source != null && source.text != null ? source.text : "";
        editText(t("Texteingabe", "Enter text"), draft, false,
                updated -> loadSource(null, updated));
    }

    private void selectClipboard() {
        try {
            String text = task(t("Lese Zwischenablage …", "Reading clipboard …"), null,
                    progress -> LinuxClipboard.readText());
            if (text != null) loadSource(null, text);
        } catch (LinuxClipboard.TooLarge error) {
            error("Text darf höchstens 1.000.000 Byte groß sein", "Text must contain at most 1,000,000 bytes");
        } catch (Exception error) {
            error("Zwischenablage konnte nicht gelesen werden", "Could not read the clipboard");
        }
    }

    private void loadSource(Path path, String draft) {
        try {
            Source chosen = task(t("Lese Quelle …", "Reading source …"), null, progress -> {
                byte[] input = path == null ? textBytes(draft) : readSource(path);
                try {
                    int nameBytes = path == null ? 0
                            : CqrArchive.fileNameByteLength(path.getFileName().toString());
                    long compressed = CompressionSizer.count(new ByteArrayInputStream(input));
                    return new Source(path, draft, input.length, compressed, nameBytes);
                } finally {
                    Arrays.fill(input, (byte) 0);
                }
            });
            if (chosen != null) source = chosen;
        } catch (InputTooLarge error) {
            error("Die Quelle darf höchstens 1.000.000 Byte groß sein",
                    "Source must contain at most 1,000,000 bytes");
        } catch (Exception error) {
            error("Quelle oder Dateiname konnte nicht gelesen werden", "Could not read source or filename");
        }
    }

    private void createDemo() {
        String sample = t("CryptoQR – Beispieldatei\nErstellt mit CryptoQR ",
                "CryptoQR – Sample file\nCreated with CryptoQR ") + VERSION + "\n\n"
                + t("Erstelle mit dieser Datei ein QR-PDF. Öffne das PDF anschließend zur Wiederherstellung.",
                "Create a QR PDF from this file. Then open the PDF to restore the file.")
                + "\n\n" + PROJECT_URL + "\n";
        try {
            Path path = LinuxOutput.save(settings.outputDirectory, "demo.txt",
                    output -> output.write(sample.getBytes(StandardCharsets.UTF_8)));
            loadSource(path, null);
        } catch (IOException error) {
            writeError();
        }
    }

    private void chooseGrid() {
        PrintGrid chosen = choose(t("A4-Raster", "A4 grid"), List.of(PrintGrid.values()));
        if (chosen != null) grid = chosen;
    }

    private void chooseReserve() {
        List<String> options = List.of(t("Keine Ersatzcodes", "No recovery codes"),
                t("1 Ersatzcode je Gruppe", "1 recovery code per group"),
                t("2 Ersatzcodes je Gruppe", "2 recovery codes per group"));
        String chosen = choose(t("Ausfallschutz", "Redundancy"), options);
        if (chosen != null) reserve = options.indexOf(chosen);
    }

    private PageEstimator.Plan printPlan() {
        return source.path == null ? PageEstimator.planText(source.compressed, grid, reserve)
                : PageEstimator.planNamed(source.compressed, source.nameBytes, grid, reserve);
    }

    private void printPreview() {
        PageEstimator.Plan plan = printPlan();
        if (plan.pages > PageEstimator.MAX_PAGES) {
            pageLimit();
            return;
        }
        BasicWindow preview = modal(t("A4-Druckvorschau", "A4 print preview"));
        Panel panel = new Panel();
        Label indicator = accent("");
        Label layout = new Label("");
        Label count = new Label(plan.dataCodes + t(" Nutzcodes", " data codes")
                + " · " + plan.reserveCodes + t(" Ersatzcodes", " recovery codes"));
        int[] page = {0};
        Runnable render = () -> {
            indicator.setText(String.format(settings.locale(),
                    t("Seite %d / %d  ·  %s  ·  QR-Größe %.1f mm", "Page %d / %d  ·  %s  ·  QR size %.1f mm"),
                    page[0] + 1, plan.pages, grid, grid.millimeters()));
            layout.setText(printSheet(plan, page[0]));
        };
        panel.addComponent(indicator);
        panel.addComponent(layout);
        panel.addComponent(count);
        if (plan.pages > 1) {
            panel.addComponent(new Button(t("Vorherige Seite", "Previous page"), () -> {
                page[0] = Math.max(0, page[0] - 1);
                render.run();
            }));
            panel.addComponent(new Button(t("Nächste Seite", "Next page"), () -> {
                page[0] = Math.min(plan.pages - 1, page[0] + 1);
                render.run();
            }));
        }
        panel.addComponent(new Button(t("Schließen", "Close"), preview::close));
        render.run();
        preview.setComponent(panel);
        gui.addWindowAndWait(preview);
    }

    private String printSheet(PageEstimator.Plan plan, int pageIndex) {
        StringBuilder sheet = new StringBuilder();
        for (int row = 0; row < grid.rows; row++) {
            for (int col = 0; col < grid.columns; col++) {
                int index = pageIndex * grid.capacity + row * grid.columns + col;
                sheet.append(index >= plan.totalCodes ? "      "
                        : plan.isReserve(index) ? " [ ▒ ]" : " [ ■ ]");
            }
            if (row + 1 < grid.rows) sheet.append('\n');
        }
        return sheet.toString();
    }

    private void encryptPdf() {
        if (printPlan().pages > PageEstimator.MAX_PAGES) {
            pageLimit();
            return;
        }
        CqrArchive.Password password = password(true);
        if (password == null) return;
        try (password) {
            Path saved = task(t("Verschlüssele …", "Encrypting …"), null, progress -> {
                byte[] input = source.path == null ? textBytes(source.text) : readSource(source.path);
                byte[] archive = null;
                try {
                    archive = source.path == null ? CqrArchive.encryptText(input, password)
                            : CqrArchive.encryptNamed(input, source.path.getFileName().toString(), password);
                    progress.accept(t("Erstelle QR-PDF …", "Creating QR PDF …"));
                    byte[] encrypted = archive;
                    return LinuxOutput.save(settings.outputDirectory, "CryptoQR-CQR2.pdf", output ->
                            LinuxQrFiles.writeEncrypted(encrypted, grid, reserve, output, settings.locale()));
                } finally {
                    Arrays.fill(input, (byte) 0);
                    if (archive != null) Arrays.fill(archive, (byte) 0);
                }
            });
            if (saved != null) {
                lastPdf = saved;
                info(t("QR-PDF gespeichert", "QR PDF saved"), display(saved.toString()), successColor());
            }
        } catch (InputTooLarge error) {
            error("Die Quelle darf höchstens 1.000.000 Byte groß sein",
                    "Source must contain at most 1,000,000 bytes");
        } catch (Exception error) {
            error("QR-PDF konnte nicht erstellt werden", "Could not create QR PDF");
        }
    }

    private void restore() {
        Panel summary = new Panel();
        summary.addComponent(accent(t("QR-Codes", "QR codes")));
        if (restore.total() > 0) {
            Label count = new Label(t("Erfasst", "Captured") + "  " + restore.collected() + " / " + restore.total());
            count.setForegroundColor(restore.complete() ? successColor() : colorAccent());
            summary.addComponent(count);
        }
        if (restore.complete()) {
            summary.addComponent(new Label(scanSummary()).setForegroundColor(successColor()));
        } else if (restore.total() == 0) {
            summary.addComponent(new Label(scanSummary()));
        }
        if (restore.rejected()) {
            Label warning = new Label(t("Fremde oder beschädigte Codes übersprungen",
                    "Skipped unrelated or damaged codes"));
            warning.setForegroundColor(warningColor());
            summary.addComponent(warning);
        }
        List<MenuAction> actions = new ArrayList<>();
        if (!restore.complete()) {
            actions.add(new MenuAction(t("PDF oder Bild öffnen", "Open PDF or image"), this::importQr));
            actions.add(new MenuAction(t("Webcam-Scan starten", "Start webcam scan"), this::scanCamera));
            actions.add(new MenuAction(t("Beispiel-PDF öffnen", "Open demo PDF"), this::importDemo));
        }
        if (restore.archive() != null) {
            actions.add(new MenuAction(t("Entschlüsseln", "Decrypt"), this::decrypt));
        }
        if (restoredText != null) {
            actions.add(new MenuAction(t("Wiederhergestellten Text öffnen", "Open restored text"), this::showText));
        }
        if (restore.collected() != 0 || restore.rejected() || restoredText != null) {
            actions.add(new MenuAction(t("Erfasste Codes zurücksetzen", "Clear captured codes"), () -> {
                restore = new RestoreSession();
                restoredText = null;
            }));
        }
        menu(summary, actions);
    }

    private void importQr() {
        Path folder = Files.isDirectory(settings.outputDirectory) ? settings.outputDirectory : home;
        Path path = chooseFile(t("PDF oder Bild öffnen", "Open PDF or image"), folder);
        if (path != null) readQr(path);
    }

    private void importDemo() {
        try (InputStream demo = CryptoQrTui.class.getResourceAsStream("/demo/CryptoQR-Demo.pdf")) {
            if (demo == null) throw new IOException("Demo missing");
            Path path = Files.createTempFile("cryptoqr-demo-", ".pdf");
            try {
                Files.copy(demo, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                info(t("Beispiel-PDF", "Demo PDF"),
                        t("Öffentliches Kennwort: ", "Public password: ") + "Hallo-CryptoQR", colorAccent());
                readQr(path);
            } finally {
                Files.deleteIfExists(path);
            }
        } catch (IOException error) {
            error("Beispiel-PDF konnte nicht geöffnet werden", "Could not open demo PDF");
        }
    }

    private void readQr(Path path) {
        int initial = restore.collected();
        try {
            Boolean completed = task(t("Lese QR-Codes …", "Reading QR codes …"), () -> {}, progress -> {
                List<String> codes = LinuxQrFiles.read(path, pages ->
                        progress.accept(t("Gelesene PDF-Seiten: ", "PDF pages read: ") + pages));
                if (Thread.currentThread().isInterrupted()) return false;
                restore.accept(codes);
                return true;
            });
            if (Boolean.FALSE.equals(completed) || completed == null) return;
            if (restore.collected() == initial && !restore.rejected()) {
                info(t("Keine neuen QR-Codes", "No new QR codes"),
                        t("Wähle weitere Bilder oder scanne den Ausdruck.", "Choose more images or scan the printout."),
                        warningColor());
            }
            restoreIfComplete();
        } catch (Exception error) {
            error("PDF oder Bild konnte nicht gelesen werden", "Could not read PDF or image");
        }
    }

    private void scanCamera() {
        Path device;
        try {
            List<Path> devices = LinuxCamera.devices();
            if (devices.isEmpty()) {
                error("Keine Webcam gefunden", "No webcam found");
                return;
            }
            device = settings.camera != null && devices.contains(settings.camera) ? settings.camera
                    : devices.size() == 1 ? devices.get(0) : choose(t("Webcam", "Webcam"), devices);
        } catch (IOException error) {
            error("Webcams konnten nicht aufgelistet werden", "Could not list webcams");
            return;
        }
        if (device == null) return;
        AtomicReference<LinuxCamera> active = new AtomicReference<>();
        try {
            task(scanSummary(), () -> {
                LinuxCamera camera = active.get();
                if (camera != null) camera.close();
            }, progress -> {
                try (LinuxCamera camera = LinuxCamera.open(device)) {
                    active.set(camera);
                    while (!Thread.currentThread().isInterrupted() && !restore.complete()) {
                        BufferedImage image = camera.nextFrame();
                        if (image == null) break;
                        int oldCount = restore.collected();
                        restore.accept(LinuxQrFiles.decode(image));
                        if (restore.collected() != oldCount) progress.accept(scanSummary());
                    }
                } finally {
                    active.set(null);
                }
                return null;
            });
            restoreIfComplete();
        } catch (Exception error) {
            error("Webcam konnte nicht verwendet werden", "Could not use webcam");
        }
    }

    private String scanSummary() {
        if (restore.complete()) return t("Genügend Codes erfasst", "Enough QR codes captured");
        int total = restore.total();
        if (total == 0) return t("Noch keine Codes erfasst", "Waiting for QR codes");
        int count = restore.collected();
        int fill = Math.min(20, 20 * count / total);
        return "▓".repeat(fill) + "░".repeat(20 - fill) + "  " + count + " / " + total;
    }

    private void restoreIfComplete() {
        if (restore.demoText() != null) {
            restoredText = restore.demoText();
            info(t("Unverschlüsselte Demo wiederhergestellt", "Unencrypted demo restored"),
                    t("CQD1-Drucktest", "CQD1 print test"), successColor());
            showText();
        } else if (restore.archive() != null) {
            decrypt();
        }
    }

    private void decrypt() {
        CqrArchive.Password password = password(false);
        if (password == null) return;
        CqrArchive.RestoredFile result = null;
        try (password) {
            result = task(t("Entschlüssele …", "Decrypting …"), null,
                    progress -> CqrArchive.decryptFile(restore.archive(), password));
            if (result == null) return;
            if (result.isText) {
                restoredText = new String(result.bytes, StandardCharsets.UTF_8);
                info(t("Text wiederhergestellt", "Text restored"),
                        t("AES-GCM-Prüfung bestanden", "AES-GCM verification passed"), successColor());
                showText();
            } else {
                String name = result.name != null ? result.name : RestoredFileType.name(result.bytes);
                byte[] bytes = result.bytes;
                Path saved = LinuxOutput.save(settings.outputDirectory, name, output -> output.write(bytes));
                info(t("AES-GCM-Prüfung bestanden", "AES-GCM verification passed"), display(saved.toString()),
                        successColor());
            }
        } catch (CqrArchive.AuthenticationException error) {
            error("Kennwort falsch oder Archiv beschädigt", "Incorrect password or damaged archive");
        } catch (CqrArchive.UnsupportedFormatException error) {
            error("Unbekanntes Archivformat", "Unsupported archive format");
        } catch (IOException error) {
            writeError();
        } catch (Exception error) {
            error("Archiv konnte nicht wiederhergestellt werden", "Could not restore archive");
        } finally {
            if (result != null) Arrays.fill(result.bytes, (byte) 0);
        }
    }

    private void showText() {
        editText(t("Wiederhergestellter Text", "Restored text"), restoredText, true,
                updated -> restoredText = updated);
    }

    private void editText(String title, String text, boolean result, Consumer<String> accepted) {
        BasicWindow editor = modal(title);
        TerminalSize available = screen.getTerminalSize();
        TextBox box = new TextBox(new TerminalSize(
                Math.max(12, Math.min(72, available.getColumns() - 8)),
                Math.max(3, Math.min(16, available.getRows() - 10))), editorText(text), TextBox.Style.MULTI_LINE);
        String originalEditorText = box.getText();
        Supplier<String> currentText = () -> {
            String content = box.getText();
            return content.equals(originalEditorText) ? text : content;
        };
        Panel panel = new Panel();
        panel.addComponent(box);
        Label status = new Label(t("Tab wechselt zu den Schaltflächen", "Tab moves to the buttons"));
        panel.addComponent(status);
        Runnable accept = () -> {
            String content = currentText.get();
            try {
                byte[] validated = textBytes(content);
                Arrays.fill(validated, (byte) 0);
                accepted.accept(content);
                editor.close();
            } catch (InputTooLarge error) {
                status.setForegroundColor(warningColor());
                status.setText(t("Text darf höchstens 1.000.000 Byte groß sein",
                        "Text must contain at most 1,000,000 bytes"));
            }
        };
        panel.addComponent(new Button(t("Übernehmen", "Apply"), accept));
        if (result) {
            panel.addComponent(new Button(t("Als Textdatei speichern", "Save as text file"), () -> {
                try {
                    byte[] bytes = textBytes(currentText.get());
                    try {
                        Path saved = LinuxOutput.save(settings.outputDirectory, "CryptoQR-Text.txt",
                                output -> output.write(bytes));
                        info(t("Text gespeichert", "Text saved"), display(saved.toString()), successColor());
                    } finally {
                        Arrays.fill(bytes, (byte) 0);
                    }
                } catch (IOException error) {
                    writeError();
                }
            }));
            panel.addComponent(new Button(t("Text kopieren", "Copy text"), () -> copyText(currentText.get())));
        }
        panel.addComponent(new Button(t("Schließen", "Close"), editor::close));
        editor.setComponent(panel);
        try {
            gui.addWindowAndWait(editor);
        } finally {
            box.setText("");
        }
    }

    private void copyText(String content) {
        try {
            task(t("Kopiere Text …", "Copying text …"), null, progress -> {
                byte[] bytes = textBytes(content);
                try {
                    LinuxClipboard.copyText(bytes);
                } finally {
                    Arrays.fill(bytes, (byte) 0);
                }
                return null;
            });
            info(t("Text kopiert", "Text copied"), "", successColor());
        } catch (InputTooLarge error) {
            error("Text darf höchstens 1.000.000 Byte groß sein", "Text must contain at most 1,000,000 bytes");
        } catch (Exception error) {
            error("Text konnte nicht in die Zwischenablage kopiert werden", "Could not copy text to the clipboard");
        }
    }

    private void openPdf(Path path) {
        try {
            new ProcessBuilder("xdg-open", path.toAbsolutePath().toString())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
        } catch (IOException error) {
            error("PDF-Betrachter konnte nicht gestartet werden", "Could not start PDF viewer");
        }
    }

    private void settings() {
        Panel summary = new Panel();
        summary.addComponent(accent(t("Ausgabeordner", "Output folder")));
        summary.addComponent(new Label(display(settings.outputDirectory.toString())));
        String camera = settings.camera == null ? t("Automatisch", "Automatic") : settings.camera.toString();
        summary.addComponent(new Label(t("Webcam", "Webcam") + "  ·  " + display(camera)));
        String theme = settings.light ? t("Hell", "Light") : t("Dunkel", "Dark");
        summary.addComponent(new Label(t("Farbschema", "Theme") + "  ·  " + theme));
        menu(summary, List.of(
                new MenuAction(t("Sprache", "Language"), this::chooseLanguage),
                new MenuAction(t("Farbschema umschalten", "Toggle theme"), this::toggleTheme),
                new MenuAction(t("Ausgabeordner ändern", "Change output folder"), this::chooseOutput),
                new MenuAction(t("Webcam wählen", "Choose webcam"), this::chooseCamera),
                new MenuAction(t("Über CryptoQR", "About CryptoQR"), () -> page = Page.ABOUT)));
    }

    private void chooseLanguage() {
        List<String> items = List.of(t("Systemsprache", "System language"), "Deutsch", "English");
        String chosen = choose(t("Sprache", "Language"), items);
        if (chosen != null) {
            settings.language = LinuxPreferences.Language.values()[items.indexOf(chosen)];
            Locale.setDefault(settings.locale());
            saveSettings();
        }
    }

    private void toggleTheme() {
        settings.light = !settings.light;
        applyTheme();
        saveSettings();
    }

    private void chooseOutput() {
        BasicWindow window = modal(t("Ausgabeordner", "Output folder"));
        Panel panel = new Panel();
        TextBox path = new TextBox(new TerminalSize(50, 1), settings.outputDirectory.toString());
        panel.addComponent(path);
        Runnable accept = () -> {
            try {
                Path chosen = Path.of(path.getText()).toAbsolutePath().normalize();
                Files.createDirectories(chosen);
                settings.outputDirectory = chosen;
                saveSettings();
                window.close();
            } catch (InvalidPathException | IOException error) {
                error("Ausgabeordner kann nicht erstellt werden", "Could not create output folder");
            }
        };
        panel.addComponent(new Button(t("Übernehmen", "Apply"), accept));
        panel.addComponent(new Button(t("Abbrechen", "Cancel"), window::close));
        window.setComponent(panel);
        gui.addWindowAndWait(window);
    }

    private void chooseCamera() {
        try {
            String automatic = t("Automatisch", "Automatic");
            List<String> options = new ArrayList<>();
            options.add(automatic);
            LinuxCamera.devices().forEach(path -> options.add(path.toString()));
            String chosen = choose(t("Webcam wählen", "Choose webcam"), options);
            if (chosen != null) {
                settings.camera = chosen.equals(automatic) ? null : Path.of(chosen);
                saveSettings();
            }
        } catch (IOException error) {
            error("Webcams konnten nicht aufgelistet werden", "Could not list webcams");
        }
    }

    private void saveSettings() {
        try {
            settings.save();
        } catch (IOException error) {
            error("Einstellungen konnten nicht gespeichert werden", "Could not save settings");
        }
    }

    private void about() {
        Panel summary = new Panel();
        summary.addComponent(accent("CryptoQR " + VERSION));
        summary.addComponent(new Label(PROJECT_URL));
        summary.addComponent(new Label("Argon2id · AES-256-GCM"));
        menu(summary, List.of(
                new MenuAction(t("Lizenzen", "Licenses"), this::showLicenses),
                new MenuAction(t("Diagnose exportieren", "Export diagnostics"), this::exportDiagnostics)));
    }

    private void exportDiagnostics() {
        String report = "CryptoQR " + VERSION + "\n"
                + "Java " + Runtime.version() + "\n"
                + System.getProperty("os.name") + " " + System.getProperty("os.arch") + "\n\n"
                + String.join("\n", diagnostics) + "\n";
        try {
            Path saved = LinuxOutput.save(settings.outputDirectory, "CryptoQR-Diagnose.txt",
                    output -> output.write(report.getBytes(StandardCharsets.UTF_8)));
            info(t("Diagnose gespeichert", "Diagnostics saved"), display(saved.toString()), successColor());
        } catch (IOException error) {
            writeError();
        }
    }

    private void showLicenses() {
        List<String> components = List.of("CryptoQR", "Bouncy Castle", "ZXing", "Lanterna (LGPL)",
                "Lanterna (GPL)", "PDFBox / ImageIO", "Java Runtime");
        List<String> resources = List.of("cryptoqr.txt", "Bouncy-Castle-MIT.txt", "ZXing-NOTICE.txt",
                "LGPL-3.0.txt", "GPL-3.0.txt", "cryptoqr.txt");
        String component = choose(t("Lizenzen", "Licenses"), components);
        if (component == null) return;
        try (InputStream input = "Java Runtime".equals(component)
                ? Files.newInputStream(Path.of(System.getProperty("java.home"), "legal", "java.base", "LICENSE"))
                : CryptoQrTui.class.getResourceAsStream("/licenses/" + resources.get(components.indexOf(component)))) {
            if (input == null) throw new IOException("License missing");
            BasicWindow license = modal(component);
            Panel panel = new Panel();
            panel.addComponent(new TextBox(new TerminalSize(
                    Math.max(12, Math.min(70, screen.getTerminalSize().getColumns() - 8)),
                    Math.max(3, screen.getTerminalSize().getRows() - 10)),
                    new String(input.readAllBytes(), StandardCharsets.UTF_8), TextBox.Style.MULTI_LINE)
                    .setReadOnly(true));
            panel.addComponent(new Button(t("Schließen", "Close"), license::close));
            license.setComponent(panel);
            gui.addWindowAndWait(license);
        } catch (IOException error) {
            error("Lizenztext wurde nicht gefunden", "License text could not be found");
        }
    }

    private CqrArchive.Password password(boolean confirm) {
        BasicWindow dialog = modal(t("Masterkennwort", "Master password"));
        Panel panel = new Panel();
        TextBox first = new TextBox(new TerminalSize(35, 1)).setMask('*');
        TextBox repeat = new TextBox(new TerminalSize(35, 1)).setMask('*');
        Label status = new Label("");
        status.setForegroundColor(warningColor());
        panel.addComponent(new Label(t("Kennwort", "Password")));
        panel.addComponent(first);
        if (confirm) {
            panel.addComponent(new Label(t("Kennwort wiederholen", "Repeat password")));
            panel.addComponent(repeat);
        }
        panel.addComponent(status);
        CqrArchive.Password[] result = {null};
        Runnable submit = () -> {
            String value = first.getText();
            if (value.isEmpty()) {
                status.setText(t("Kennwort fehlt", "Password is required"));
                return;
            }
            if (confirm && !Normalizer.normalize(value, Normalizer.Form.NFC)
                    .equals(Normalizer.normalize(repeat.getText(), Normalizer.Form.NFC))) {
                status.setText(t("Die Kennwörter stimmen nicht überein", "Passwords do not match"));
                return;
            }
            char[] chars = value.toCharArray();
            try {
                result[0] = CqrArchive.Password.fromChars(chars);
            } finally {
                Arrays.fill(chars, '\0');
            }
            dialog.close();
        };
        Button show = new Button(t("Kennwort anzeigen", "Show password"));
        panel.addComponent(show);
        show.addListener(button -> {
            boolean visible = first.getMask() == null;
            first.setMask(visible ? '*' : null);
            repeat.setMask(visible ? '*' : null);
            button.setLabel(visible ? t("Kennwort anzeigen", "Show password")
                    : t("Kennwort verbergen", "Hide password"));
        });
        panel.addComponent(new Button(confirm ? t("Verschlüsseln", "Encrypt")
                : t("Entschlüsseln", "Decrypt"), submit));
        panel.addComponent(new Button(t("Abbrechen", "Cancel"), dialog::close));
        addShortcut(dialog, key -> key.getKeyType() == KeyType.Enter
                && (dialog.getFocusedInteractable() == first || dialog.getFocusedInteractable() == repeat), () -> {
            if (confirm && dialog.getFocusedInteractable() == first) dialog.setFocusedInteractable(repeat);
            else submit.run();
        });
        dialog.setComponent(panel);
        try {
            gui.addWindowAndWait(dialog);
            return result[0];
        } finally {
            first.setText("");
            repeat.setText("");
        }
    }

    private <T> T task(String caption, Runnable cancel, Job<T> job) throws Exception {
        BasicWindow progress = modal(t("Verarbeitung", "Processing"));
        progress.setCloseWindowWithEscape(false);
        Panel panel = new Panel();
        Label status = accent(caption);
        panel.addComponent(status);
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicBoolean stopping = new AtomicBoolean();
        Thread worker = new Thread(() -> {
            try {
                result.set(job.run(message -> gui.getGUIThread().invokeLater(() -> {
                    if (!stopping.get()) status.setText(message);
                })));
            } catch (Throwable error) {
                failure.set(error);
            } finally {
                gui.getGUIThread().invokeLater(progress::close);
            }
        }, "cryptoqr-worker");
        if (cancel != null) {
            Runnable stop = () -> {
                if (stopping.compareAndSet(false, true)) {
                    status.setText(t("Breche ab …", "Stopping …"));
                    worker.interrupt();
                    cancel.run();
                }
            };
            panel.addComponent(new Button(t("Abbrechen", "Cancel"), stop));
            addShortcut(progress, key -> key.getKeyType() == KeyType.Escape, stop);
        }
        progress.setComponent(panel);
        gui.addWindow(progress);
        worker.start();
        gui.waitForWindowToClose(progress);
        if (worker.isAlive()) worker.join();
        if (stopping.get()) return null;
        Throwable error = failure.get();
        if (error instanceof Exception exception) {
            recordDiagnostic(exception.getClass().getName());
            throw exception;
        }
        if (error instanceof Error fatal) throw fatal;
        return result.get();
    }

    private void menu(Panel summary, List<MenuAction> actions) {
        menu(summary, actions, null);
    }

    private void menu(Panel summary, List<MenuAction> actions, Panel inlinePreview) {
        Page current = page;
        BasicWindow window = new BasicWindow();
        window.setHints(List.of(Window.Hint.FULL_SCREEN, Window.Hint.NO_DECORATIONS));
        window.setEnableDirectionBasedMovements(true);
        window.setCloseWindowWithEscape(true);
        for (Page tab : TABS) {
            addShortcut(window, key -> key.getKeyType() == tab.key, () -> {
                if (page != tab) {
                    page = tab;
                    window.close();
                }
            });
        }
        addShortcut(window, key -> key.getKeyType() == KeyType.F10, () -> {
            exit = true;
            window.close();
        });
        Panel root = new Panel(new BorderLayout());
        Panel header = new Panel(new LinearLayout(Direction.VERTICAL).setSpacing(0));
        Label title = new Label("").setLabelWidth(null).setBackgroundColor(surfaceColor()).addStyle(SGR.BOLD);
        header.addComponent(title);
        Panel tabBar = new Panel(new LinearLayout(Direction.HORIZONTAL).setSpacing(1));
        List<Label> tabLabels = new ArrayList<>();
        Page activeTab = current == Page.ABOUT ? Page.SETTINGS : current;
        for (Page tab : TABS) {
            Label label = new Label("").setLabelWidth(null).setBackgroundColor(surfaceColor());
            if (tab == activeTab) {
                label.setBackgroundColor(tabColor());
                label.setForegroundColor(settings.light ? TextColor.ANSI.WHITE : DARK).addStyle(SGR.BOLD);
            }
            tabLabels.add(label);
            tabBar.addComponent(label);
        }
        header.addComponent(tabBar);
        HomeBanner banner = current == Page.HOME ? new HomeBanner(colorAccent()) : null;
        if (banner != null) header.addComponent(banner, LinearLayout.createLayoutData(LinearLayout.Alignment.Center));
        root.addComponent(header, BorderLayout.Location.TOP);

        Panel body = new Panel(new BorderLayout());
        Panel commands = new Panel(new LinearLayout(Direction.VERTICAL).setSpacing(0));
        Runnable[] selected = {null};
        for (MenuAction action : actions) {
            Button button = new Button(" " + action.label() + " ", () -> {
                selected[0] = action.task();
                window.close();
            });
            button.setRenderer(new Button.FlatButtonRenderer());
            commands.addComponent(button, LinearLayout.createLayoutData(LinearLayout.Alignment.Fill));
        }
        Component actionFrame = commands.withBorder(Borders.singleLine(t("Aktionen", "Actions")));
        Panel actionColumn = new Panel();
        actionColumn.addComponent(actionFrame, LinearLayout.createLayoutData(LinearLayout.Alignment.Fill));
        body.addComponent(actionColumn, BorderLayout.Location.LEFT);
        Panel details = new Panel();
        String detailsTitle = switch (current) {
            case HOME -> t("Überblick", "Overview");
            case ENCRYPT -> t("Druckplanung", "Print plan");
            case RESTORE -> t("Scanstatus", "Scan status");
            case SETTINGS -> t("Konfiguration", "Configuration");
            case ABOUT -> t("Projekt", "Project");
        };
        Component detailsFrame = summary.withBorder(Borders.singleLine(detailsTitle));
        details.addComponent(detailsFrame,
                GridLayout.createLayoutData(GridLayout.Alignment.FILL, GridLayout.Alignment.BEGINNING, true, false));
        body.addComponent(details, BorderLayout.Location.CENTER);
        root.addComponent(body, BorderLayout.Location.CENTER);

        Label footer = new Label("").setLabelWidth(null).setBackgroundColor(surfaceColor());
        root.addComponent(footer, BorderLayout.Location.BOTTOM);
        Consumer<TerminalSize> resize = size -> {
            int columns = size.getColumns();
            boolean wide = columns >= 72;
            String pageName = t(current.german, current.english);
            String heading = current == Page.HOME ? pageName + "  /  Version " + VERSION
                    : "CryptoQR  " + VERSION + "  /  " + pageName;
            title.setText(padded(" " + heading, columns));
            for (int i = 0; i < TABS.size(); i++) {
                Page tab = TABS.get(i);
                String name = columns < 40 ? "" : " " + t(columns < 61 ? tab.shortGerman : tab.german, tab.english);
                tabLabels.get(i).setText(" " + tab.key + name + " ");
            }
            actionColumn.setLayoutData(wide ? BorderLayout.Location.LEFT : BorderLayout.Location.TOP);
            if (banner != null) {
                int actionsHeight = actionColumn.getPreferredSize().getRows();
                int detailsHeight = detailsFrame.getPreferredSize().getRows();
                int bodyHeight = wide ? Math.max(actionsHeight, detailsHeight) : actionsHeight + detailsHeight;
                int controlsHeight = title.getPreferredSize().getRows() + tabBar.getPreferredSize().getRows()
                        + footer.getPreferredSize().getRows();
                banner.fit(columns, size.getRows() - controlsHeight - bodyHeight);
            }
            int detailRows = size.getRows() - header.getPreferredSize().getRows() - 1;
            if (!wide) detailRows -= actionColumn.getPreferredSize().getRows();
            if (inlinePreview != null) {
                inlinePreview.setVisible(false);
                int previewRows = detailsFrame.getPreferredSize().getRows() + inlinePreview.getPreferredSize().getRows();
                inlinePreview.setVisible(detailRows >= previewRows);
            }
            int detailGap = !wide && detailRows > detailsFrame.getPreferredSize().getRows() ? 1 : 0;
            details.setLayoutManager(new GridLayout(1)
                    .setLeftMarginSize(wide ? 2 : 0).setRightMarginSize(0)
                    .setTopMarginSize(detailGap).setBottomMarginSize(0));
            footer.setText(padded(footerText(current, columns), columns));
        };
        resize.accept(screen.getTerminalSize());
        window.addWindowListener(new WindowListenerAdapter() {
            @Override
            public void onResized(Window resized, TerminalSize oldSize, TerminalSize newSize) {
                if (!newSize.equals(oldSize)) resize.accept(newSize);
            }
        });
        window.setComponent(root);
        gui.addWindowAndWait(window);
        if (selected[0] != null) {
            selected[0].run();
        } else if (!exit && page == current) {
            switch (current) {
                case HOME -> exit = true;
                case ABOUT -> page = Page.SETTINGS;
                default -> page = Page.HOME;
            }
        }
    }

    private String footerText(Page current, int columns) {
        if (columns < 46) return current == Page.HOME ? " Tab  Enter  F10" : " Tab  Enter  Esc  F10";
        String selection = columns < 61 ? t(" Tab Wechseln   Enter OK", " Tab Navigate   Enter OK")
                : t(" ↑↓/Tab Wechseln   Enter Auswählen", " ↑↓/Tab Navigate   Enter Select");
        String back = current == Page.HOME ? "" : t("   Esc Zurück", "   Esc Back");
        return selection + back + t("   F10 Ende", "   F10 Quit");
    }

    private static String padded(String text, int columns) {
        return text + " ".repeat(Math.max(0, columns - text.length()));
    }

    private void addShortcut(BasicWindow window, Predicate<KeyStroke> matches, Runnable action) {
        window.addWindowListener(new WindowListenerAdapter() {
            @Override
            public void onInput(Window basePane, KeyStroke key, AtomicBoolean deliverEvent) {
                if (matches.test(key)) {
                    deliverEvent.set(false);
                    action.run();
                }
            }
        });
    }

    private BasicWindow modal(String title) {
        BasicWindow window = new BasicWindow(title);
        window.setHints(List.of(Window.Hint.CENTERED, Window.Hint.MODAL, Window.Hint.FIT_TERMINAL_WINDOW));
        window.setCloseWindowWithEscape(true);
        return window;
    }

    private <T> T choose(String title, List<T> items) {
        ListSelectDialogBuilder<T> builder = new ListSelectDialogBuilder<>();
        builder.setTitle(title);
        items.forEach(builder::addListItem);
        ListSelectDialog<T> dialog = builder.build();
        dialog.setCloseWindowWithEscape(true);
        return dialog.showDialog(gui);
    }

    private Path chooseFile(String title, Path root) {
        FileDialog dialog = new FileDialogBuilder().setTitle(title).setSelectedFile(root.toFile())
                .setActionLabel(t("Öffnen", "Open")).build();
        dialog.setCloseWindowWithEscape(true);
        File selected = dialog.showDialog(gui);
        return selected == null ? null : selected.toPath().toAbsolutePath().normalize();
    }

    private void info(String title, String message, TextColor color) {
        BasicWindow dialog = modal(title);
        Panel panel = new Panel();
        if (!message.isEmpty()) {
            int width = Math.max(12, Math.min(76, screen.getTerminalSize().getColumns() - 10));
            Label notice = new Label(message);
            notice.setLabelWidth(width);
            notice.setForegroundColor(color);
            panel.addComponent(notice);
        }
        panel.addComponent(new Button("OK", dialog::close));
        dialog.setComponent(panel);
        gui.addWindowAndWait(dialog);
    }

    private void recordDiagnostic(String event) {
        if (diagnostics.size() == 100) diagnostics.removeFirst();
        diagnostics.addLast(Instant.now() + "  " + event);
    }

    private void error(String german, String english) {
        recordDiagnostic(english);
        info(t("Fehler", "Error"), t(german, english), warningColor());
    }

    private void writeError() {
        error("Datei konnte nicht gespeichert werden", "Could not save file");
    }

    private void pageLimit() {
        error("Das QR-PDF darf höchstens 50 Seiten haben", "QR PDF must contain at most 50 pages");
    }

    private void applyTheme() {
        TextColor base = settings.light ? new TextColor.RGB(237, 243, 246) : DARK;
        TextColor foreground = settings.light ? DARK : new TextColor.RGB(218, 234, 241);
        TextColor field = settings.light ? TextColor.ANSI.WHITE : new TextColor.RGB(29, 45, 59);
        SimpleTheme theme = SimpleTheme.makeTheme(true, foreground, base, foreground, field,
                settings.light ? TextColor.ANSI.WHITE : DARK, colorAccent(), base);
        TextColor border = settings.light ? new TextColor.RGB(97, 113, 139) : new TextColor.RGB(99, 121, 152);
        theme.addOverride(AbstractBorder.class, border, base);
        gui.setTheme(theme);
    }

    private TextColor surfaceColor() {
        return settings.light ? new TextColor.RGB(219, 228, 238) : new TextColor.RGB(32, 43, 62);
    }

    private TextColor tabColor() {
        return settings.light ? new TextColor.RGB(91, 61, 154) : new TextColor.RGB(174, 151, 255);
    }

    private Label accent(String text) {
        return new Label(text).setForegroundColor(colorAccent()).addStyle(SGR.BOLD);
    }

    private TextColor colorAccent() {
        return settings.light ? new TextColor.RGB(0, 94, 103) : CYAN;
    }

    private TextColor successColor() {
        return settings.light ? new TextColor.RGB(12, 103, 52) : MINT;
    }

    private TextColor warningColor() {
        return settings.light ? new TextColor.RGB(126, 67, 8) : AMBER;
    }

    private String t(String german, String english) {
        return settings.locale().equals(Locale.ENGLISH) ? english : german;
    }

    private static String display(String value) {
        return value.replaceAll("\\p{Cc}", "�");
    }

    private static String editorText(String text) {
        // Keep the original text for export if the editor's visual representation is unchanged.
        return text.replace("\r\n", "\n").replace('\r', '\n').replaceAll("[\\p{Cc}&&[^\n\t]]", "�");
    }

    private static byte[] readSource(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IOException("Not a regular file");
        try (InputStream stream = Files.newInputStream(path)) {
            return checkLimit(stream.readNBytes(CqrArchive.MAX_INPUT + 1));
        }
    }

    private static byte[] textBytes(String text) throws InputTooLarge {
        return checkLimit(text.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] checkLimit(byte[] bytes) throws InputTooLarge {
        if (bytes.length > CqrArchive.MAX_INPUT) {
            Arrays.fill(bytes, (byte) 0);
            throw new InputTooLarge();
        }
        return bytes;
    }

    private static final class InputTooLarge extends IOException {}
}
