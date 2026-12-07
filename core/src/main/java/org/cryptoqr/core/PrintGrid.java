package org.cryptoqr.core;

/** QR positions in PDF points on the A4 page, including each code's quiet zone. */
public enum PrintGrid {
    TWO_BY_TWO(2, 2), TWO_BY_THREE(2, 3), TWO_BY_FOUR(2, 4),
    THREE_BY_THREE(3, 3), THREE_BY_FOUR(3, 4), FOUR_BY_FOUR(4, 4);

    public static final int PAGE_WIDTH = 595;
    public static final int PAGE_HEIGHT = 842;
    public static final float MARGIN = 25f;
    private static final float TOP = 83f;
    private static final float BOTTOM = 53f;
    public final int columns;
    public final int rows;
    public final int capacity;
    public final float codeSize;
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

    public float x(int slot) {
        return MARGIN + (slot % columns) * cellWidth + (cellWidth - codeSize) / 2;
    }

    public float y(int slot) {
        return TOP + (slot / columns) * cellHeight + 3;
    }

    public float millimeters() {
        return codeSize * 25.4f / 72;
    }

    @Override public String toString() {
        return columns + " × " + rows;
    }
}
