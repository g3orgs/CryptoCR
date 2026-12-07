package org.cryptoqr.core;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/** QR encoding and positions shared by the Android and Linux PDF writers. */
public final class QrPrintLayout {
    public static final String PROJECT_URL = "https://github.com/g3orgs/CryptoCR";
    public static final int HEADING_BASELINE = 30;
    public static final int CRYPTO_BASELINE = 47;
    public static final int PAGE_INFO_BASELINE = 61;
    public static final int LABEL_OFFSET = 12;
    public static final int PARAMETERS_BASELINE = 811;
    public static final int LINK_BASELINE = 823;
    static final int QR_VERSION = 20;
    static final int QUIET_ZONE = 4;
    static final int DATA_MODULES = 17 + 4 * QR_VERSION;
    public static final int SYMBOL_SIZE = DATA_MODULES + 2 * QUIET_ZONE;
    private static final Map<EncodeHintType, Object> HINTS = new EnumMap<>(EncodeHintType.class);

    static {
        HINTS.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.Q);
        HINTS.put(EncodeHintType.QR_VERSION, QR_VERSION);
        HINTS.put(EncodeHintType.QR_MASK_PATTERN, 1);
        HINTS.put(EncodeHintType.MARGIN, QUIET_ZONE);
    }

    private QrPrintLayout() {}

    public static BitMatrix encode(String frame) throws WriterException {
        return new QRCodeWriter().encode(frame, BarcodeFormat.QR_CODE, SYMBOL_SIZE, SYMBOL_SIZE, HINTS);
    }

    public static boolean isReserve(String frame) {
        return Character.digit(frame.charAt(24), 16) >= Character.digit(frame.charAt(25), 16);
    }

    /** Receives horizontal runs in PDF coordinates, with the origin at the lower left. */
    @FunctionalInterface
    public interface DarkRun {
        void add(int x, int y, int width, int height) throws IOException;
    }

    public static void plot(BitMatrix matrix, DarkRun path) throws IOException {
        int modules = matrix.getWidth();
        for (int row = 0; row < modules; row++) {
            int run = -1;
            for (int column = 0; column <= modules; column++) {
                boolean dark = column < modules && matrix.get(column, row);
                if (dark && run < 0) run = column;
                if (!dark && run >= 0) {
                    path.add(run, modules - row - 1, column - run, 1);
                    run = -1;
                }
            }
        }
    }
}
