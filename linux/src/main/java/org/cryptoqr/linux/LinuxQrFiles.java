package org.cryptoqr.linux;

import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.RenderDestination;
import org.apache.pdfbox.util.Matrix;
import org.cryptoqr.core.CqrFrames;
import org.cryptoqr.core.PageEstimator;
import org.cryptoqr.core.PrintGrid;
import org.cryptoqr.core.QrImageDecoder;
import org.cryptoqr.core.QrPrintLayout;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.FileImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Renders print PDFs and reads QR frames from PDFs, image files, text and camera frames. */
final class LinuxQrFiles {
    private static final long PDF_MEMORY_BYTES = 4L * 1024 * 1024;
    private static final int TEXT_LIMIT_BYTES = 3_000_000;
    private static final int IMAGE_LIMIT_PIXELS = 4000;
    private static final String FONT_RESOURCE =
            "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf";

    private LinuxQrFiles() {}

    static List<String> read(Path path) throws IOException {
        return read(path, count -> {});
    }

    static List<String> read(Path path, IntConsumer pagesRead) throws IOException {
        checkInterrupted();
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) return readPdf(path, pagesRead);
        if (name.endsWith(".txt")) return readText(path);
        return readImage(path);
    }

    private static List<String> readPdf(Path path, IntConsumer pagesRead) throws IOException {
        LinkedHashSet<String> frames = new LinkedHashSet<>();
        try (PDDocument pdf = PDDocument.load(path.toFile(), MemoryUsageSetting.setupMixed(PDF_MEMORY_BYTES))) {
            if (pdf.getNumberOfPages() > PageEstimator.MAX_PAGES) {
                throw new IOException("PDF: " + pdf.getNumberOfPages() + " > " + PageEstimator.MAX_PAGES);
            }
            PDFRenderer renderer = new PDFRenderer(pdf);
            renderer.setSubsamplingAllowed(true);
            for (int page = 0; page < pdf.getNumberOfPages(); page++) {
                checkInterrupted();
                PDRectangle box = pdf.getPage(page).getCropBox();
                float width = box.getWidth();
                float height = box.getHeight();
                if (!Float.isFinite(width) || !Float.isFinite(height) || width <= 0 || height <= 0) {
                    throw new IOException("Invalid PDF page size");
                }
                float scale = Math.min(4.0f, 3400f / Math.max(width, height));
                BufferedImage image = renderer.renderImage(page, scale, ImageType.RGB, RenderDestination.PRINT);
                try {
                    checkInterrupted();
                    frames.addAll(decode(image, true));
                } finally {
                    image.flush();
                }
                pagesRead.accept(page + 1);
            }
        }
        return new ArrayList<>(frames);
    }

    private static List<String> readText(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            byte[] data = input.readNBytes(TEXT_LIMIT_BYTES + 1);
            if (data.length > TEXT_LIMIT_BYTES) throw new IOException("QR text > 3 MB");
            checkInterrupted();
            return QrImageDecoder.decodeText(new String(data, StandardCharsets.UTF_8));
        }
    }

    private static List<String> readImage(Path path) throws IOException {
        try (FileImageInputStream input = new FileImageInputStream(path.toFile())) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Unsupported QR image format");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int longestSide = Math.max(reader.getWidth(0), reader.getHeight(0));
                int sample = 1;
                while ((longestSide - 1) / sample >= IMAGE_LIMIT_PIXELS) sample *= 2;
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(sample, sample, 0, 0);
                BufferedImage image = reader.read(0, param);
                try {
                    checkInterrupted();
                    return decode(image, true);
                } finally {
                    image.flush();
                }
            } finally {
                reader.dispose();
            }
        }
    }

    static List<String> decode(BufferedImage image) {
        return decode(image, false);
    }

    private static List<String> decode(BufferedImage image, boolean usePrintGrid) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        return QrImageDecoder.decode(pixels, width, height, usePrintGrid);
    }

    static void writeEncrypted(byte[] archive, PrintGrid grid, int reserve,
                               OutputStream output, Locale locale) throws IOException {
        checkInterrupted();
        List<String> frames;
        try {
            frames = CqrFrames.fromArchive(archive, reserve);
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("Unable to prepare QR frames", error);
        }
        String magic = new String(archive, 0, 4, StandardCharsets.US_ASCII);
        int pageCount = (frames.size() + grid.capacity - 1) / grid.capacity;
        if (pageCount > PageEstimator.MAX_PAGES) {
            throw new IOException("PDF: " + pageCount + " > " + PageEstimator.MAX_PAGES);
        }
        boolean german = locale.getLanguage().equals(Locale.GERMAN.getLanguage());
        try (PDDocument pdf = new PDDocument(MemoryUsageSetting.setupMixed(PDF_MEMORY_BYTES));
             InputStream fontFile = PDDocument.class.getResourceAsStream(FONT_RESOURCE)) {
            if (fontFile == null) throw new IOException("Missing PDF font");
            PDFont font = PDType0Font.load(pdf, fontFile, true);
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                checkInterrupted();
                PDPage page = new PDPage(new PDRectangle(PrintGrid.PAGE_WIDTH, PrintGrid.PAGE_HEIGHT));
                pdf.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(pdf, page)) {
                    text(stream, font, 15, PrintGrid.MARGIN, QrPrintLayout.HEADING_BASELINE,
                            "CryptoQR " + magic + (german ? " | Verschlüsseltes Archiv" : " | Encrypted archive"));
                    text(stream, font, 9, PrintGrid.MARGIN, QrPrintLayout.CRYPTO_BASELINE,
                            "Argon2id v0x13: 64 MiB, t=3, p=4, NFC/UTF-8 | AES-256-GCM");
                    text(stream, font, 9, PrintGrid.MARGIN, QrPrintLayout.PAGE_INFO_BASELINE,
                            String.format(locale, german
                                    ? "Seite %d/%d | Codes: %d | Reserve je Gruppe: %d"
                                    : "Page %d/%d | Codes: %d | Spare codes per group: %d",
                                    pageIndex + 1, pageCount, frames.size(), reserve));
                    for (int slot = 0; slot < grid.capacity; slot++) {
                        int position = pageIndex * grid.capacity + slot;
                        if (position == frames.size()) break;
                        drawCode(stream, font, grid, slot, frames, position, german);
                    }
                    text(stream, font, 8, PrintGrid.MARGIN, QrPrintLayout.PARAMETERS_BASELINE,
                            "zlib/DEFLATE | Nonce 12 B | Tag 16 B | "
                                    + (german ? "AAD: 48-Byte-Header" : "AAD: 48-byte header"));
                    String suffix = (magic.equals("CQR2") ? "2" : "1") + (german ? ".md" : ".en.md");
                    text(stream, font, 8, PrintGrid.MARGIN, QrPrintLayout.LINK_BASELINE,
                            (german ? "Offenes Format: " : "Open format: ") + "KRYPTOFORMAT-v" + suffix
                                    + (german ? " und " : " and ") + "QR-FORMAT-v" + suffix);
                    projectLink(page, stream, font);
                }
            }
            checkInterrupted();
            pdf.save(output);
        }
    }

    private static void drawCode(PDPageContentStream stream, PDFont font, PrintGrid grid, int slot,
                                 List<String> frames, int position, boolean german) throws IOException {
        String frame = frames.get(position);
        BitMatrix matrix;
        try {
            matrix = QrPrintLayout.encode(frame);
        } catch (WriterException error) {
            throw new IOException("Unable to encode QR frame", error);
        }
        if (matrix.getWidth() != QrPrintLayout.SYMBOL_SIZE || matrix.getHeight() != QrPrintLayout.SYMBOL_SIZE) {
            throw new IOException("Invalid QR matrix size");
        }
        float x = grid.x(slot);
        float y = grid.y(slot);
        float scale = grid.codeSize / matrix.getWidth();
        stream.saveGraphicsState();
        stream.transform(new Matrix(scale, 0, 0, scale, x, PrintGrid.PAGE_HEIGHT - y - grid.codeSize));
        QrPrintLayout.plot(matrix, stream::addRect);
        stream.fill();
        stream.restoreGraphicsState();

        String prefix = QrPrintLayout.isReserve(frame) ? (german ? "Ersatz" : "Spare") : (german ? "Daten" : "Data");
        String label = prefix + " " + (position + 1) + "/" + frames.size();
        float width = font.getStringWidth(label) * 9 / 1000;
        text(stream, font, 9, x + (grid.codeSize - width) / 2,
                y + grid.codeSize + QrPrintLayout.LABEL_OFFSET, label);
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
        String url = QrPrintLayout.PROJECT_URL;
        float width = font.getStringWidth(url) * 8 / 1000;
        float x = PrintGrid.PAGE_WIDTH - PrintGrid.MARGIN - width;
        float baseline = PrintGrid.PAGE_HEIGHT - QrPrintLayout.LINK_BASELINE;
        text(stream, font, 8, x, QrPrintLayout.LINK_BASELINE, url);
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
        action.setURI(url);
        link.setAction(action);
        page.getAnnotations().add(link);
    }

    private static void checkInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }
}
