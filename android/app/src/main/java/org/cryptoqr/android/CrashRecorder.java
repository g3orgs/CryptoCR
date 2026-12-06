package org.cryptoqr.android;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.PrintWriter;
import java.io.StringWriter;

/** Saves the most recent uncaught exception for diagnosis after restart. */
final class CrashRecorder {
    private static boolean installed;

    static synchronized void install(Context context) {
        if (installed) return;
        installed = true;
        Context app = context.getApplicationContext();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                DiagnosticLog.recordException("UNCAUGHT " + thread.getName(), error);
                StringWriter buffer = new StringWriter();
                error.printStackTrace(new PrintWriter(buffer));
                String report = buffer.toString();
                if (report.length() > 12_000) report = report.substring(0, 12_000);
                app.getSharedPreferences("demo_diagnostics", Context.MODE_PRIVATE)
                        .edit().putString("last_crash", report)
                        .putBoolean("last_crash_imported", false).commit();
            } catch (Throwable ignored) {
                // Preserve Android's normal crash handling even if recording fails.
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    static String last(Context context) {
        return context.getSharedPreferences("demo_diagnostics", Context.MODE_PRIVATE)
                .getString("last_crash", "");
    }

    static void importLast(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(
                "demo_diagnostics", Context.MODE_PRIVATE);
        String report = preferences.getString("last_crash", "");
        if (report == null || report.isEmpty()
                || preferences.getBoolean("last_crash_imported", false)) return;
        if (DiagnosticLog.record("LAST_CRASH_FULL_BEGIN\n" + report
                + "\nLAST_CRASH_FULL_END")) {
            preferences.edit().putBoolean("last_crash_imported", true).commit();
        }
    }
}
