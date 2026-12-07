package org.cryptoqr.android;

import android.content.Context;
import android.content.res.Resources;

import com.google.zxing.common.BitMatrix;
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

import org.cryptoqr.core.CqrFrames;
import org.cryptoqr.core.PrintGrid;
import org.cryptoqr.core.QrPrintLayout;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Writes encrypted archives as A4 pages with vector QR codes and a readable, clickable project link. */
final class DemoPdfWriter {
    private static final String FONT_ASSET = "com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf";

    static void writeEncrypted(Context context, byte[] archive, PrintGrid grid, int reserve,
                               OutputStream output) throws Exception {
        List<String> frames = CqrFrames.fromArchive(archive, reserve);
        String magic = new String(archive, 0, 4, StandardCharsets.US_ASCII);
        Resources res = context.getResources();
        int pageCount = (frames.size() + grid.capacity - 1) / grid.capacity;
        PDFBoxResourceLoader.init(context.getApplicationContext());
        try (PDDocument pdf = new PDDocument(MemoryUsageSetting.setupMixed(4L * 1024 * 1024)
                     .setTempDir(context.getCacheDir()));
             InputStream fontFile = context.getAssets().open(FONT_ASSET)) {
            PDFont font = PDType0Font.load(pdf, fontFile, true);
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                PDPage page = new PDPage(new PDRectangle(PrintGrid.PAGE_WIDTH, PrintGrid.PAGE_HEIGHT));
                pdf.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(pdf, page)) {
                    text(stream, font, 15, PrintGrid.MARGIN, QrPrintLayout.HEADING_BASELINE,
                            res.getString(R.string.pdf_heading, magic));
                    text(stream, font, 9, PrintGrid.MARGIN, QrPrintLayout.CRYPTO_BASELINE,
                            res.getString(R.string.pdf_crypto));
                    text(stream, font, 9, PrintGrid.MARGIN, QrPrintLayout.PAGE_INFO_BASELINE,
                            res.getString(R.string.pdf_page, pageIndex + 1, pageCount, frames.size(), reserve));
                    for (int slot = 0; slot < grid.capacity; slot++) {
                        int position = pageIndex * grid.capacity + slot;
                        if (position == frames.size()) break;
                        String frame = frames.get(position);
                        BitMatrix matrix = QrPrintLayout.encode(frame);
                        if (matrix.getWidth() != QrPrintLayout.SYMBOL_SIZE
                                || matrix.getHeight() != QrPrintLayout.SYMBOL_SIZE) {
                            throw new IOException(res.getString(R.string.pdf_matrix_error));
                        }
                        float x = grid.x(slot), y = grid.y(slot);
                        drawCode(stream, matrix, x, y, grid.codeSize);
                        boolean spare = QrPrintLayout.isReserve(frame);
                        String label = res.getString(spare ? R.string.pdf_spare : R.string.pdf_data,
                                position + 1, frames.size());
                        float width = font.getStringWidth(label) * 9 / 1000;
                        text(stream, font, 9, x + (grid.codeSize - width) / 2,
                                y + grid.codeSize + QrPrintLayout.LABEL_OFFSET, label);
                    }
                    text(stream, font, 8, PrintGrid.MARGIN, QrPrintLayout.PARAMETERS_BASELINE,
                            res.getString(R.string.pdf_parameters));
                    text(stream, font, 8, PrintGrid.MARGIN, QrPrintLayout.LINK_BASELINE,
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
        QrPrintLayout.plot(matrix, stream::addRect);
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
        float width = font.getStringWidth(QrPrintLayout.PROJECT_URL) * 8 / 1000;
        float x = PrintGrid.PAGE_WIDTH - PrintGrid.MARGIN - width;
        float baseline = PrintGrid.PAGE_HEIGHT - QrPrintLayout.LINK_BASELINE;
        text(stream, font, 8, x, QrPrintLayout.LINK_BASELINE, QrPrintLayout.PROJECT_URL);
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
        action.setURI(QrPrintLayout.PROJECT_URL);
        link.setAction(action);
        page.getAnnotations().add(link);
    }
}
