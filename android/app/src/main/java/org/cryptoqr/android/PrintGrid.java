package org.cryptoqr.android;

/** QR positions in PDF points on the A4 page, including each code's quiet zone. */
enum PrintGrid {
    TWO_BY_TWO(2, 2), TWO_BY_THREE(2, 3), TWO_BY_FOUR(2, 4),
    THREE_BY_THREE(3, 3), THREE_BY_FOUR(3, 4), FOUR_BY_FOUR(4, 4);

    static final int PAGE_WIDTH = 595;
    static final int PAGE_HEIGHT = 842;
    static final float MARGIN = 25f;
    private static final float TOP = 83f;
    private static final float BOTTOM = 53f;
    final int columns;
    final int rows;
    final int capacity;
    final float codeSize;
    private final float cellWidth;
    private final float cellHeight;

    PrintGrid(int columns, int rows) {
        this.columns = columns;
        this.rows = rows;
        capacity = columns * rows;
        cellWidth = (PAGE_WIDTH - 2 * MARGIN) / columns;
        cellHeight = (PAGE_HEIGHT - TOP - BOTTOM) / rows;
        codeSize = Math.min(cellWidth - 20, cellHeight - 25);
    }

    float x(int slot) {
        return MARGIN + (slot % columns) * cellWidth + (cellWidth - codeSize) / 2;
    }

    float y(int slot) {
        return TOP + (slot / columns) * cellHeight + 3;
    }

    float millimeters() {
        return codeSize * 25.4f / 72;
    }

    @Override public String toString() {
        return columns + " × " + rows;
    }
}
