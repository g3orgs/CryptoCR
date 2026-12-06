package org.cryptoqr.android;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Local diagnostics mirrored only to a folder whose write access was tested. */
final class DiagnosticLog {
    private static Context app;
    private static File privateFile;
    private static Uri externalUri;
    private static String externalName;
    private static boolean mirrorReady;
    private static boolean initialized;

    static synchronized void init(Context context) {
        if (initialized) return;
        initialized = true;
        app = context.getApplicationContext();
        privateFile = new File(app.getFilesDir(), "cryptoqr-diagnose-latest.txt");
        try {
            byte[] previous = privateFile.exists() ? Files.readAllBytes(privateFile.toPath()) : null;
            try (FileOutputStream output = new FileOutputStream(privateFile, false)) {
                if (previous != null && previous.length > 0) {
                    int start = Math.max(0, previous.length - 20_000);
                    output.write("Voriger Lauf (gekürzt):\n".getBytes(StandardCharsets.UTF_8));
                    output.write(previous, start, previous.length - start);
                    output.write("\nNeuer Lauf:\n".getBytes(StandardCharsets.UTF_8));
                }
            }
            Uri tree = OutputFolder.selected(app);
            if (tree != null) {
                try { attachFolder(tree); }
                catch (Exception error) { record("DIAGNOSTIC_FOLDER_UNAVAILABLE "
                        + error.getClass().getSimpleName()); }
            }
            record("START " + deviceInfo());
            record("EXTERNAL_LOG " + (externalUri == null ? "unavailable" : externalName));
        } catch (Throwable failure) {
            // Diagnostics may never prevent the app from starting.
            record("DIAGNOSTIC_SETUP_FAILED " + failure.getClass().getSimpleName());
        }
    }

    static synchronized boolean record(String event) {
        if (privateFile == null) return false;
        try {
            String line = timestamp() + " " + event + "\n";
            try (FileOutputStream output = new FileOutputStream(privateFile, true)) {
                output.write(line.getBytes(StandardCharsets.UTF_8));
            }
            mirrorToFolder();
            return true;
        } catch (Throwable ignored) {
            // Keep normal app behavior even if a vendor's Downloads provider fails.
            return false;
        }
    }

    static synchronized void recordException(String stage, Throwable error) {
        if (error == null) return;
        StringBuilder report = new StringBuilder(stage).append(' ')
                .append(error.getClass().getName());
        Throwable current = error;
        for (int cause = 0; current != null && cause < 3; cause++, current = current.getCause()) {
            if (cause > 0) report.append("\nCAUSE ").append(current.getClass().getName());
            StackTraceElement[] frames = current.getStackTrace();
            for (int i = 0; i < Math.min(frames.length, 14); i++) {
                StackTraceElement frame = frames[i];
                report.append("\nAT ").append(frame.getClassName()).append('.')
                        .append(frame.getMethodName()).append(':').append(frame.getLineNumber());
            }
        }
        record(report.toString());
    }

    static synchronized String externalName() {
        return mirrorReady ? externalName : null;
    }

    /** Creating and writing the real log file is the write-permission preflight. */
    static synchronized void useFolder(Context context, Uri tree) throws IOException {
        if (!initialized) init(context);
        attachFolder(tree);
        record("EXTERNAL_LOG_READY " + externalName);
    }

    static synchronized String read() {
        if (privateFile == null) return "Diagnose noch nicht initialisiert";
        try {
            byte[] bytes = Files.readAllBytes(privateFile.toPath());
            int start = Math.max(0, bytes.length - 30_000);
            return new String(bytes, start, bytes.length - start, StandardCharsets.UTF_8);
        } catch (Exception error) {
            return "Diagnose konnte nicht gelesen werden: " + error.getClass().getSimpleName();
        }
    }

    private static void mirrorToFolder() {
        if (externalUri == null || app == null) return;
        try (OutputStream output = app.getContentResolver().openOutputStream(externalUri, "wt")) {
            if (output == null) {
                mirrorReady = false;
                return;
            }
            output.write(Files.readAllBytes(privateFile.toPath()));
            mirrorReady = true;
        } catch (Exception ignored) {
            mirrorReady = false;
            // The private copy remains available for the next launch.
        }
    }

    private static void attachFolder(Uri tree) throws IOException {
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        String name = "CryptoQR-Diagnose-" + format.format(new Date()) + ".txt";
        OutputFolder.CreatedFile created = OutputFolder.create(app, tree, name, "text/plain");
        try (OutputStream output = app.getContentResolver().openOutputStream(created.uri, "wt")) {
            if (output == null) throw new IOException("Diagnose-Datei nicht beschreibbar");
            output.write(Files.readAllBytes(privateFile.toPath()));
            output.flush();
        } catch (Exception error) {
            OutputFolder.delete(app, created.uri);
            if (error instanceof IOException) throw (IOException) error;
            throw new IOException("Diagnose-Datei nicht beschreibbar", error);
        }
        externalUri = created.uri;
        externalName = created.name;
        mirrorReady = true;
    }

    private static String deviceInfo() {
        String version = "unknown";
        long code = -1;
        int target = app.getApplicationInfo().targetSdkVersion;
        StringBuilder permissions = new StringBuilder();
        try {
            PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(),
                    PackageManager.GET_PERMISSIONS);
            version = info.versionName;
            code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            if (info.requestedPermissions != null) {
                for (String permission : info.requestedPermissions) {
                    if (permissions.length() > 0) permissions.append(',');
                    String shortName = permission.substring(permission.lastIndexOf('.') + 1);
                    permissions.append(shortName).append('=')
                            .append(app.checkSelfPermission(permission)
                                    == PackageManager.PERMISSION_GRANTED ? "granted" : "denied");
                }
            }
        } catch (Exception ignored) { }
        return "manufacturer=" + safe(Build.MANUFACTURER) + " model=" + safe(Build.MODEL)
                + " android=" + safe(Build.VERSION.RELEASE) + " sdk=" + Build.VERSION.SDK_INT
                + " security_patch=" + safe(Build.VERSION.SECURITY_PATCH)
                + " target=" + target + " app=" + safe(version) + " code=" + code
                + " permissions=" + permissions;
    }

    private static String safe(String value) {
        return value == null ? "unknown" : value.replace('\n', '_').replace('\r', '_');
    }

    private static String timestamp() {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date());
    }
}
