package org.cryptoqr.linux;

import com.googlecode.lanterna.SGR;
import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.gui2.GridLayout;
import com.googlecode.lanterna.gui2.Label;
import com.googlecode.lanterna.gui2.Panel;

final class HomeBanner extends Panel {
    // "CryptoQR" rendered once in Glenn Chappell's FIGlet Big font.
    private static final String WORDMARK = String.join("\n",
            "  _____                  _         ____  _____",
            " / ____|                | |       / __ \\|  __ \\",
            "| |     _ __ _   _ _ __ | |_ ___ | |  | | |__) |",
            "| |    | '__| | | | '_ \\| __/ _ \\| |  | |  _  /",
            "| |____| |  | |_| | |_) | || (_) | |__| | | \\ \\",
            " \\_____|_|   \\__, | .__/ \\__\\___/ \\___\\_\\_|  \\_\\",
            "              __/ | |",
            "             |___/|_|");

    private final GridLayout margins = new GridLayout(1).setLeftMarginSize(0).setRightMarginSize(0);
    private final Label name = new Label(WORDMARK);
    private final TerminalSize fullSize = name.getPreferredSize();

    HomeBanner(TextColor ink) {
        setLayoutManager(margins);
        addComponent(name.setForegroundColor(ink).addStyle(SGR.BOLD));
    }

    void fit(int columns, int rows) {
        int spareRows = rows - fullSize.getRows();
        boolean big = columns >= fullSize.getColumns() && spareRows >= 0;
        margins.setTopMarginSize(big && spareRows >= 2 ? 1 : 0);
        margins.setBottomMarginSize(big && spareRows >= 1 ? 1 : 0);
        name.setText(big ? WORDMARK : "CryptoQR");
    }
}
