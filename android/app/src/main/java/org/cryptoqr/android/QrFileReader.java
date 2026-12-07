package org.cryptoqr.android;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import org.cryptoqr.core.PageEstimator;
import org.cryptoqr.core.QrImageDecoder;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Reads CQR1, CQR2 and CQD1 frames from images, PDFs or copied text files. */
final class QrFileReader {
    static final class ReadError extends Exception {
        final int messageId;

        ReadError(int messageId) {
            this.messageId = messageId;
        }
    }

    static List<String> read(ContentResolver resolver, Uri uri) throws Exception {
        String mime = resolver.getType(uri);
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(java.util.Locale.ROOT);
        if ("application/pdf".equals(mime) || path.endsWith(".pdf")) {
            return readPdf(resolver, uri);
        }
        if ((mime != null && mime.startsWith("image/")) || path.endsWith(".png")
                || path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".webp")) {
            return readImage(resolver, uri);
        }
        if ("text/plain".equals(mime) || path.endsWith(".txt")) {
            return readText(resolver, uri);
        }
        throw new ReadError(R.string.import_select);
    }

    private static List<String> readPdf(ContentResolver resolver, Uri uri) throws Exception {
        LinkedHashSet<String> frames = new LinkedHashSet<>();
        try (ParcelFileDescriptor descriptor = resolver.openFileDescriptor(uri, "r")) {
            if (descriptor == null) throw new ReadError(R.string.import_pdf_unreadable);
            try (PdfRenderer renderer = new PdfRenderer(descriptor)) {
                if (renderer.getPageCount() > PageEstimator.MAX_PAGES) {
                    throw new ReadError(R.string.import_pdf_limit);
                }
                for (int number = 0; number < renderer.getPageCount(); number++) {
                    try (PdfRenderer.Page page = renderer.openPage(number)) {
                        float scale = Math.min(4.0f, 3400f / Math.max(page.getWidth(), page.getHeight()));
                        int width = Math.max(1, Math.round(page.getWidth() * scale));
                        int height = Math.max(1, Math.round(page.getHeight() * scale));
                        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                        try {
                            bitmap.eraseColor(Color.WHITE);
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                            frames.addAll(decodeBitmap(bitmap));
                        } finally {
                            bitmap.recycle();
                        }
                    }
                }
            }
        }
        return new ArrayList<>(frames);
    }

    private static List<String> readImage(ContentResolver resolver, Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new ReadError(R.string.import_image_unreadable);
            BitmapFactory.decodeStream(input, null, bounds);
        }
        if (bounds.outWidth < 1 || bounds.outHeight < 1) {
            throw new ReadError(R.string.import_image_format);
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth / options.inSampleSize,
                bounds.outHeight / options.inSampleSize) > 4000) {
            options.inSampleSize *= 2;
        }
        try (InputStream input = resolver.openInputStream(uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
            if (bitmap == null) throw new ReadError(R.string.import_image_format);
            try {
                return decodeBitmap(bitmap);
            } finally {
                bitmap.recycle();
            }
        }
    }

    private static List<String> readText(ContentResolver resolver, Uri uri) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new ReadError(R.string.import_text_unreadable);
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                bytes.write(buffer, 0, count);
                if (bytes.size() > 3_000_000) throw new ReadError(R.string.import_text_limit);
            }
        }
        return QrImageDecoder.decodeText(bytes.toString("UTF-8"));
    }

    private static List<String> decodeBitmap(Bitmap bitmap) {
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        return QrImageDecoder.decode(pixels, width, height, true);
    }
}
