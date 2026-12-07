package org.cryptoqr.core;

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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Decodes photographed codes and the fixed print grids used by CryptoQR PDFs. */
public final class QrImageDecoder {
    private static final Map<DecodeHintType, Object> HINTS = new EnumMap<>(DecodeHintType.class);
    static {
        HINTS.put(DecodeHintType.POSSIBLE_FORMATS, java.util.Collections.singletonList(BarcodeFormat.QR_CODE));
        HINTS.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    }

    private QrImageDecoder() {}

    public static List<String> decode(int[] pixels, int width, int height, boolean usePrintGrid) {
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
        if (usePrintGrid && frames.size() < PrintGrid.FOUR_BY_FOUR.capacity) {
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

    private static PrintGrid decodeKnownGrid(int[] pixels, int width, int height,
                                             LinkedHashSet<String> frames) {
        PrintGrid bestMatch = null;
        int bestScore = 0;
        for (PrintGrid grid : PrintGrid.values()) {
            int matchedSlots = 0;
            for (int slot = 0; slot < grid.capacity; slot++) {
                float xPt = grid.x(slot);
                float yPt = grid.y(slot);
                float codeSize = grid.codeSize;
                BitMatrix matrix = new BitMatrix(QrPrintLayout.DATA_MODULES);
                for (int yy = 0; yy < QrPrintLayout.DATA_MODULES; yy++) {
                    for (int xx = 0; xx < QrPrintLayout.DATA_MODULES; xx++) {
                        float moduleX = (xx + QrPrintLayout.QUIET_ZONE + 0.5f) * codeSize / QrPrintLayout.SYMBOL_SIZE;
                        float moduleY = (yy + QrPrintLayout.QUIET_ZONE + 0.5f) * codeSize / QrPrintLayout.SYMBOL_SIZE;
                        int x = Math.round((xPt + moduleX) / PrintGrid.PAGE_WIDTH * width);
                        int y = Math.round((yPt + moduleY) / PrintGrid.PAGE_HEIGHT * height);
                        if (x < 0 || y < 0 || x >= width || y >= height) continue;
                        int pixel = pixels[y * width + x];
                        int luminance = (((pixel >>> 16) & 255) + ((pixel >>> 8) & 255)
                                + (pixel & 255)) / 3;
                        if (luminance < 128) matrix.set(xx, yy);
                    }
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

    public static List<String> decodeText(String text) {
        LinkedHashSet<String> frames = new LinkedHashSet<>();
        for (String magic : new String[]{"CQD1", "CQR1", "CQR2"}) {
            for (int start = text.indexOf(magic); start >= 0;
                 start = text.indexOf(magic, start + 4)) {
                if (start + 694 <= text.length()) frames.add(text.substring(start, start + 694));
            }
        }
        return new ArrayList<>(frames);
    }
}
