package org.cryptoqr.android;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.multi.GenericMultipleBarcodeReader;
import com.google.zxing.qrcode.decoder.Decoder;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Reads CQR1, CQR2 and CQD1 frames from images, PDFs or copied text files. */
final class QrFileReader {
    private static final Map<DecodeHintType, Object> HINTS = new EnumMap<>(DecodeHintType.class);
    static {
        HINTS.put(DecodeHintType.POSSIBLE_FORMATS, java.util.Collections.singletonList(BarcodeFormat.QR_CODE));
        HINTS.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    }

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
                if (renderer.getPageCount() > 50) {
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
        String text = bytes.toString("UTF-8");
        LinkedHashSet<String> frames = new LinkedHashSet<>();
        for (String magic : new String[]{"CQD1", "CQR1", "CQR2"}) {
            for (int start = text.indexOf(magic); start >= 0;
                 start = text.indexOf(magic, start + 4)) {
                if (start + 694 <= text.length()) frames.add(text.substring(start, start + 694));
            }
        }
        return new ArrayList<>(frames);
    }

    private static List<String> decodeBitmap(Bitmap bitmap) {
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        BinaryBitmap source = new BinaryBitmap(new HybridBinarizer(
                new RGBLuminanceSource(width, height, pixels)));
        LinkedHashSet<String> frames = new LinkedHashSet<>();
        try {
            Result[] found = new GenericMultipleBarcodeReader(new MultiFormatReader())
                    .decodeMultiple(source, HINTS);
            for (Result result : found) addFrame(frames, result);
        } catch (NotFoundException ignored) {
            // A single code or a difficult page may still decode below.
        }
        try {
            addFrame(frames, new MultiFormatReader().decode(source, HINTS));
        } catch (NotFoundException ignored) {
            // Grid fallback below handles densely packed CryptoQR pages.
        }
        if (frames.size() < PrintGrid.FOUR_BY_FOUR.capacity) {
            // Fixed module sampling reads even small vector QR codes from a rendered PDF.
            // The 2×4 and 3×4 geometries also cover the legacy 6/8 and 10/12 layouts.
            PrintGrid matched = decodeKnownGrid(pixels, width, height, frames);
            if (source.isCropSupported() && (matched == null || frames.size() < matched.capacity)) {
                if (matched != null) {
                    decodeGridCrops(matched, source, width, height, frames);
                } else {
                    for (PrintGrid grid : PrintGrid.values()) {
                        decodeGridCrops(grid, source, width, height, frames);
                    }
                }
            }
        }
        return new ArrayList<>(frames);
    }

    private static void addFrame(LinkedHashSet<String> frames, Result result) {
        String value = result.getText();
        if (value != null && !value.isEmpty()) frames.add(value);
    }

    private static void decodeGridCrops(PrintGrid grid, BinaryBitmap source, int width, int height,
                                        LinkedHashSet<String> frames) {
        for (int slot = 0; slot < grid.capacity; slot++) {
            int x = Math.round((grid.x(slot) - 5) * width / PrintGrid.PAGE_WIDTH);
            int y = Math.round((grid.y(slot) - 5) * height / PrintGrid.PAGE_HEIGHT);
            int cropWidth = Math.round((grid.codeSize + 10) * width / PrintGrid.PAGE_WIDTH);
            int cropHeight = Math.round((grid.codeSize + 10) * height / PrintGrid.PAGE_HEIGHT);
            if (cropWidth < 1 || cropHeight < 1 || x + cropWidth > width
                    || y + cropHeight > height) continue;
            try {
                addFrame(frames, new MultiFormatReader().decode(
                        source.crop(x, y, cropWidth, cropHeight), HINTS));
            } catch (NotFoundException ignored) {
                // This cell is empty or belongs to the other grid profile.
            }
        }
    }

    static PrintGrid decodeKnownGrid(int[] pixels, int width, int height,
                                     LinkedHashSet<String> frames) {
        PrintGrid bestMatch = null;
        int bestScore = 0;
        for (PrintGrid grid : PrintGrid.values()) {
            int matchedSlots = 0;
            for (int slot = 0; slot < grid.capacity; slot++) {
                float xPt = grid.x(slot);
                float yPt = grid.y(slot);
                float codeSize = grid.codeSize;
                BitMatrix matrix = new BitMatrix(97);
                for (int yy = 0; yy < 97; yy++) for (int xx = 0; xx < 97; xx++) {
                    int x = Math.round((xPt + (xx + 4.5f) * codeSize / 105f) / PrintGrid.PAGE_WIDTH * width);
                    int y = Math.round((yPt + (yy + 4.5f) * codeSize / 105f) / PrintGrid.PAGE_HEIGHT * height);
                    if (x < 0 || y < 0 || x >= width || y >= height) continue;
                    int pixel = pixels[y * width + x];
                    int luminance = (((pixel >>> 16) & 255) + ((pixel >>> 8) & 255)
                            + (pixel & 255)) / 3;
                    if (luminance < 128) matrix.set(xx, yy);
                }
                try {
                    String text = new Decoder().decode(matrix).getText();
                    if ((text.startsWith("CQD1") || text.startsWith("CQR1")
                            || text.startsWith("CQR2"))
                            && text.length() == 694) {
                        frames.add(text);
                        matchedSlots++;
                    }
                } catch (ReaderException ignored) {
                    // This cell is blank or not aligned to the CryptoQR layout.
                }
            }
            if (matchedSlots > bestScore) {
                bestMatch = grid;
                bestScore = matchedSlots;
            }
        }
        return bestMatch;
    }
}
