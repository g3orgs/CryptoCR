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
        private final Uri tree;

        CreatedFile(Uri tree, Uri uri, String name) {
            this.tree = tree;
            this.uri = uri;
            this.name = name;
        }

        String location(Context context) {
            return folderName(context, tree) + "/" + displayName(context, uri, name);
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
        return tree == null ? context.getString(R.string.feedback_folder_none)
                : context.getString(R.string.feedback_folder_selected, folderName(context, tree));
    }

    private static String folderName(Context context, Uri tree) {
        String id = DocumentsContract.getTreeDocumentId(tree);
        // Only Android's external-storage provider uses volume:relative/path IDs.
        if ("com.android.externalstorage.documents".equals(tree.getAuthority())) {
            int split = id.indexOf(':');
            if (split > 0) {
                String volume = id.substring(0, split);
                String root = "primary".equals(volume)
                        ? context.getString(R.string.feedback_storage_internal) : volume;
                return id.length() == split + 1 ? root : root + "/" + id.substring(split + 1);
            }
        }
        // Document IDs from cloud and other providers are opaque.
        return displayName(context, rootDocument(tree), id);
    }

    private static String displayName(Context context, Uri document, String fallback) {
        try (Cursor cursor = context.getContentResolver().query(document,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String displayed = cursor.getString(0);
                if (displayed != null && !displayed.isEmpty()) return displayed;
            }
        } catch (RuntimeException ignored) {
            // A provider can allow writing even when its metadata is unavailable.
        }
        return fallback;
    }

    static CreatedFile create(Context context, String name, String mime) throws IOException {
        Uri tree = selected(context);
        if (tree == null) throw new SecurityException(context.getString(R.string.feedback_no_write_access));
        return create(context, tree, name, mime);
    }

    static CreatedFile create(Context context, Uri tree, String name, String mime)
            throws IOException {
        if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\")) {
            throw new IOException(context.getString(R.string.feedback_filename_invalid));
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
            throw new IOException(context.getString(R.string.feedback_folder_list_error), error);
        }
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        for (int index = 0; index < 1000; index++) {
            String candidate = index == 0 ? name : stem + " (" + index + ")" + extension;
            if (existing.contains(candidate)) continue;
            try {
                Uri document = DocumentsContract.createDocument(resolver, root, mime, candidate);
                if (document != null) return new CreatedFile(tree, document, displayName(context, document, candidate));
            } catch (RuntimeException error) {
                throw new IOException(context.getString(R.string.feedback_storage_error), error);
            }
            throw new IOException(context.getString(R.string.feedback_storage_error));
        }
        throw new IOException(context.getString(R.string.feedback_filename_exhausted));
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
