package org.cryptoqr.android;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** A4 QR pages for encrypted CQR1 archives and the separate plaintext CQD1 demo. */
final class DemoPdfWriter {
    static void write(byte[] utf8, int perPage, OutputStream output) throws Exception {
        writeFrames(DemoFrames.fromUtf8(utf8), perPage, 0, null, output);
    }

    static void writeEncrypted(byte[] archive, int perPage, int reserve,
                               OutputStream output) throws Exception {
        String magic = new String(archive, 0, 4, StandardCharsets.US_ASCII);
        writeFrames(CqrFrames.fromArchive(archive, reserve), perPage, reserve, magic, output);
    }

    private static void writeFrames(List<String> frames, int perPage, int reserve,
                                    String magic, OutputStream output) throws Exception {
        boolean encrypted = magic != null;
        if (perPage != 6 && perPage != 8 && perPage != 10 && perPage != 12) {
            throw new IllegalArgumentException("Ungültige Seitendichte");
        }
        int columns = perPage <= 8 ? 2 : 3;
        int rows = 4;
        float pageWidth = 595, pageHeight = 842;
        float margin = 25, top = 83, bottom = 53;
        float cellWidth = (pageWidth - 2 * margin) / columns;
        float cellHeight = (pageHeight - top - bottom) / rows;
        float codeSize = Math.min(cellWidth - 20, cellHeight - 25);
        int pageCount = (frames.size() + perPage - 1) / perPage;
        PdfDocument pdf = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.Q);
        hints.put(EncodeHintType.QR_VERSION, 20);
        hints.put(EncodeHintType.QR_MASK_PATTERN, 1);
        hints.put(EncodeHintType.MARGIN, 4);
        QRCodeWriter encoder = new QRCodeWriter();
        try {
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(595, 842, pageIndex + 1).create();
                PdfDocument.Page page = pdf.startPage(info);
                Canvas canvas = page.getCanvas();
                canvas.drawColor(Color.WHITE);
                paint.setTextSize(15);
                paint.setFakeBoldText(true);
                canvas.drawText(encrypted ? "CryptoQR " + magic + " | verschluesseltes Archiv"
                        : "CryptoQR | Klartext-Demotest", margin, 30, paint);
                paint.setFakeBoldText(false);
                paint.setTextSize(9);
                canvas.drawText(encrypted
                        ? "Argon2id v0x13: 64 MiB, t=3, p=4, NFC/UTF-8 | AES-256-GCM"
                        : "Bei 100% auf A4 drucken | Keine echten Zugangsdaten", margin, 47, paint);
                canvas.drawText("Seite " + (pageIndex + 1) + "/" + pageCount + " | "
                        + frames.size() + " Codes"
                        + (encrypted ? " | Reserve je Gruppe: " + reserve : ""), margin, 61, paint);
                for (int slot = 0; slot < perPage; slot++) {
                    int position = pageIndex * perPage + slot;
                    if (position >= frames.size()) break;
                    int row = slot / columns;
                    int col = slot % columns;
                    float cellLeft = margin + col * cellWidth;
                    float cellTop = top + row * cellHeight;
                    float x = cellLeft + (cellWidth - codeSize) / 2;
                    float y = cellTop + 3;
                    BitMatrix matrix = encoder.encode(frames.get(position), BarcodeFormat.QR_CODE,
                            105, 105, hints);
                    if (matrix.getWidth() != 105 || matrix.getHeight() != 105) {
                        throw new IllegalStateException("Unerwartete QR-Matrix");
                    }
                    float module = codeSize / 105;
                    for (int yy = 0; yy < 105; yy++) {
                        int run = -1;
                        for (int xx = 0; xx <= 105; xx++) {
                            boolean dark = xx < 105 && matrix.get(xx, yy);
                            if (dark && run < 0) run = xx;
                            if (!dark && run >= 0) {
                                canvas.drawRect(x + run * module, y + yy * module,
                                        x + xx * module, y + (yy + 1) * module, paint);
                                run = -1;
                            }
                        }
                    }
                    paint.setFakeBoldText(true);
                    paint.setTextSize(9);
                    String label = (encrypted ? magic + " " : "DEMO ")
                            + (position + 1) + "/" + frames.size();
                    canvas.drawText(label, cellLeft + (cellWidth - paint.measureText(label)) / 2,
                            y + codeSize + 12, paint);
                    paint.setFakeBoldText(false);
                }
                paint.setTextSize(8);
                canvas.drawText(encrypted
                        ? "zlib/DEFLATE | Nonce 12 B | Tag 16 B | AAD: 48-B-Header"
                        : "Mit CryptoQR Android scannen. Reihenfolge ist egal.", margin, 811, paint);
                canvas.drawText(encrypted
                        ? "Offenes Format: KRYPTOFORMAT-v" + (magic.equals("CQR2") ? "2" : "1")
                        + ".md und QR-FORMAT-v" + (magic.equals("CQR2") ? "2" : "1") + ".md"
                        : "CQD1 ist unverschluesselter Testtext, kein Passwort-Backup.",
                        margin, 823, paint);
                pdf.finishPage(page);
            }
            pdf.writeTo(output);
        } finally {
            pdf.close();
        }
    }
}
