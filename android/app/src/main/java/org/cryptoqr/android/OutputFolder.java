package org.cryptoqr.android;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** A user-selected SAF folder shared by exports, restored files and diagnostics. */
final class OutputFolder {
    private static final String PREFERENCES = "output_folder";
    private static final String KEY_URI = "tree_uri";

    static final class CreatedFile {
        final Uri uri;
        final String name;

        CreatedFile(Uri uri, String name) {
            this.uri = uri;
            this.name = name;
        }
    }

    private OutputFolder() { }

    static Uri selected(Context context) {
        String value = preferences(context).getString(KEY_URI, null);
        if (value == null) return null;
        Uri tree = Uri.parse(value);
        for (UriPermission permission : context.getContentResolver().getPersistedUriPermissions()) {
            if (tree.equals(permission.getUri()) && permission.isReadPermission()
                    && permission.isWritePermission()) return tree;
        }
        return null;
    }

    static void remember(Context context, Uri tree) {
        preferences(context).edit().putString(KEY_URI, tree.toString()).apply();
    }

    static String label(Context context) {
        Uri tree = selected(context);
        if (tree == null) return "Kein Speicherordner gewählt";
        try {
            Uri root = rootDocument(tree);
            try (Cursor cursor = context.getContentResolver().query(root,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    String name = cursor.getString(0);
                    if (name != null && !name.isEmpty()) return "Speicherordner: " + name;
                }
            }
        } catch (Exception ignored) { }
        return "Speicherordner gewählt";
    }

    static CreatedFile create(Context context, String name, String mime) throws IOException {
        Uri tree = selected(context);
        if (tree == null) throw new IOException("Speicherordner wählen oder Schreibzugriff erneuern");
        return create(context, tree, name, mime);
    }

    static CreatedFile create(Context context, Uri tree, String name, String mime)
            throws IOException {
        if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\")) {
            throw new IOException("Ungültiger Dateiname");
        }
        ContentResolver resolver = context.getContentResolver();
        Uri root = rootDocument(tree);
        Set<String> existing = new HashSet<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,
                DocumentsContract.getTreeDocumentId(tree));
        try (Cursor cursor = resolver.query(children,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null) {
                while (cursor.moveToNext()) existing.add(cursor.getString(0));
            }
        } catch (RuntimeException error) {
            throw new IOException("Ordnerinhalt nicht lesbar", error);
        }
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        for (int index = 0; index < 1000; index++) {
            String candidate = index == 0 ? name : stem + " (" + index + ")" + extension;
            if (existing.contains(candidate)) continue;
            try {
                Uri document = DocumentsContract.createDocument(resolver, root, mime, candidate);
                if (document != null) return new CreatedFile(document, candidate);
            } catch (RuntimeException error) {
                throw new IOException("Keine Schreibberechtigung für den Speicherordner", error);
            }
            throw new IOException("Datei konnte im Speicherordner nicht angelegt werden");
        }
        throw new IOException("Zu viele Dateien mit gleichem Namen");
    }

    static void delete(Context context, Uri document) {
        if (document == null) return;
        try {
            DocumentsContract.deleteDocument(context.getContentResolver(), document);
        } catch (Exception ignored) { }
    }

    private static Uri rootDocument(Uri tree) {
        return DocumentsContract.buildDocumentUriUsingTree(tree,
                DocumentsContract.getTreeDocumentId(tree));
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
