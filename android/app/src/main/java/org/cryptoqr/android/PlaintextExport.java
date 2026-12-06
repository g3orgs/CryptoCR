package org.cryptoqr.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** A user-approved write can finish while rotation replaces the Activity. */
final class PlaintextExport {
    private final int successMessage;
    private Consumer<PlaintextExport> listener;
    private boolean done;
    String location;

    PlaintextExport(int successMessage) {
        this.successMessage = successMessage;
    }

    void observe(Consumer<PlaintextExport> callback) {
        listener = callback;
        if (done && listener != null) listener.accept(this);
    }

    void display(OperationFeedback feedback) {
        if (location == null) feedback.error(R.string.feedback_storage_error);
        else feedback.success(successMessage, location);
    }

    void start(Context context, Executor worker, byte[] bytes, String name, String mime) {
        worker.execute(() -> {
            OutputFolder.CreatedFile target = null;
            String saved = null;
            try {
                target = OutputFolder.create(context, name, mime);
                try (OutputStream out = context.getContentResolver().openOutputStream(target.uri, "wt")) {
                    if (out == null) throw new IOException();
                    out.write(bytes);
                }
                saved = target.location(context);
            } catch (Exception error) {
                if (target != null) OutputFolder.delete(context, target.uri);
                DiagnosticLog.recordException("PLAINTEXT_EXPORT_ERROR", error);
            } finally {
                Arrays.fill(bytes, (byte) 0);
            }
            String result = saved;
            new Handler(Looper.getMainLooper()).post(() -> {
                location = result;
                done = true;
                if (listener != null) listener.accept(this);
            });
        });
    }
}
