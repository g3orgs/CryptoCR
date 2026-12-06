package org.cryptoqr.android;

import android.content.Context;
import android.content.res.Resources;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.font.PDFont;
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font;
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;
import com.tom_roush.pdfbox.util.Matrix;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Writes encrypted archives as A4 pages with vector QR codes and a readable, clickable project link. */
final class DemoPdfWriter {
    private static final String PROJECT_URL = "https://github.com/g3orgs/CryptoCR";
    private static final int LINK_BASELINE = 823;
    private static final String FONT_ASSET = "com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf";

    static void writeEncrypted(Context context, byte[] archive, PrintGrid grid, int reserve,
                               OutputStream output) throws Exception {
        List<String> frames = CqrFrames.fromArchive(archive, reserve);
        String magic = new String(archive, 0, 4, StandardCharsets.US_ASCII);
        Resources res = context.getResources();
        int pageCount = (frames.size() + grid.capacity - 1) / grid.capacity;
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.Q);
        hints.put(EncodeHintType.QR_VERSION, 20);
        hints.put(EncodeHintType.QR_MASK_PATTERN, 1);
        hints.put(EncodeHintType.MARGIN, 4);
        QRCodeWriter encoder = new QRCodeWriter();
        PDFBoxResourceLoader.init(context.getApplicationContext());
        try (PDDocument pdf = new PDDocument(MemoryUsageSetting.setupMixed(4L * 1024 * 1024)
                     .setTempDir(context.getCacheDir()));
             InputStream fontFile = context.getAssets().open(FONT_ASSET)) {
            PDFont font = PDType0Font.load(pdf, fontFile, true);
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                PDPage page = new PDPage(new PDRectangle(PrintGrid.PAGE_WIDTH, PrintGrid.PAGE_HEIGHT));
                pdf.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(pdf, page)) {
                    text(stream, font, 15, PrintGrid.MARGIN, 30, res.getString(R.string.pdf_heading, magic));
                    text(stream, font, 9, PrintGrid.MARGIN, 47, res.getString(R.string.pdf_crypto));
                    text(stream, font, 9, PrintGrid.MARGIN, 61,
                            res.getString(R.string.pdf_page, pageIndex + 1, pageCount, frames.size(), reserve));
                    for (int slot = 0; slot < grid.capacity; slot++) {
                        int position = pageIndex * grid.capacity + slot;
                        if (position == frames.size()) break;
                        String frame = frames.get(position);
                        BitMatrix matrix = encoder.encode(frame, BarcodeFormat.QR_CODE, 105, 105, hints);
                        if (matrix.getWidth() != 105 || matrix.getHeight() != 105) {
                            throw new IOException(res.getString(R.string.pdf_matrix_error));
                        }
                        float x = grid.x(slot), y = grid.y(slot);
                        drawCode(stream, matrix, x, y, grid.codeSize);
                        boolean spare = Character.digit(frame.charAt(24), 16) >= Character.digit(frame.charAt(25), 16);
                        String label = res.getString(spare ? R.string.pdf_spare : R.string.pdf_data,
                                position + 1, frames.size());
                        float width = font.getStringWidth(label) * 9 / 1000;
                        text(stream, font, 9, x + (grid.codeSize - width) / 2, y + grid.codeSize + 12, label);
                    }
                    text(stream, font, 8, PrintGrid.MARGIN, 811, res.getString(R.string.pdf_parameters));
                    text(stream, font, 8, PrintGrid.MARGIN, LINK_BASELINE,
                            res.getString(R.string.pdf_format, magic.equals("CQR2") ? "2" : "1"));
                    projectLink(page, stream, font);
                }
            }
            pdf.save(output);
        }
    }

    private static void drawCode(PDPageContentStream stream, BitMatrix matrix,
                                 float x, float y, float size) throws IOException {
        int modules = matrix.getWidth();
        float scale = size / modules;
        stream.saveGraphicsState();
        stream.transform(new Matrix(scale, 0, 0, scale, x, PrintGrid.PAGE_HEIGHT - y - size));
        for (int row = 0; row < modules; row++) {
            int run = -1;
            for (int column = 0; column <= modules; column++) {
                boolean dark = column < modules && matrix.get(column, row);
                if (dark && run < 0) run = column;
                if (!dark && run >= 0) {
                    stream.addRect(run, modules - row - 1, column - run, 1);
                    run = -1;
                }
            }
        }
        stream.fill();
        stream.restoreGraphicsState();
    }

    private static void text(PDPageContentStream stream, PDFont font, float size, float x,
                             float baselineFromTop, String value) throws IOException {
        stream.beginText();
        stream.setFont(font, size);
        stream.newLineAtOffset(x, PrintGrid.PAGE_HEIGHT - baselineFromTop);
        stream.showText(value);
        stream.endText();
    }

    private static void projectLink(PDPage page, PDPageContentStream stream, PDFont font) throws IOException {
        float width = font.getStringWidth(PROJECT_URL) * 8 / 1000;
        float x = PrintGrid.PAGE_WIDTH - PrintGrid.MARGIN - width;
        float baseline = PrintGrid.PAGE_HEIGHT - LINK_BASELINE;
        text(stream, font, 8, x, LINK_BASELINE, PROJECT_URL);
        stream.setLineWidth(0.45f);
        stream.moveTo(x, baseline - 1.5f);
        stream.lineTo(x + width, baseline - 1.5f);
        stream.stroke();
        PDAnnotationLink link = new PDAnnotationLink();
        link.setRectangle(new PDRectangle(x - 2, baseline - 3, width + 4, 13));
        PDBorderStyleDictionary border = new PDBorderStyleDictionary();
        border.setWidth(0);
        link.setBorderStyle(border);
        PDActionURI action = new PDActionURI();
        action.setURI(PROJECT_URL);
        link.setAction(action);
        page.getAnnotations().add(link);
    }
}
