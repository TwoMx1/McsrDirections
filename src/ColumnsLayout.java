/*
 * Copyright (C) 2026 2Mx
 * SPDX-License-Identifier: GPL-3.0-only
 */
import java.awt.*;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Five columns that never shrink below their content; surplus space goes outside Angle. */
public final class ColumnsLayout implements LayoutManager {
    private static final int COLUMNS = 5, ROW_HEIGHT = 40;
    private final BooleanSupplier automatic;
    private final Supplier<int[]> requestedWidths;
    public ColumnsLayout(BooleanSupplier automatic, Supplier<int[]> requestedWidths) {
        this.automatic = automatic; this.requestedWidths = requestedWidths;
    }
    public void addLayoutComponent(String name, Component component) { }
    public void removeLayoutComponent(Component component) { }
    public int[] requiredWidths(Container parent) {
        int[] widths = new int[COLUMNS];
        for (int i = 0; i < parent.getComponentCount(); i++) {
            Component cell = parent.getComponent(i);
            if (cell.isVisible()) widths[i % COLUMNS] = Math.max(widths[i % COLUMNS], cell.getPreferredSize().width + 12);
        }
        if (!automatic.getAsBoolean()) {
            int[] requested = requestedWidths.get();
            for (int i = 0; i < COLUMNS; i++) widths[i] = Math.max(widths[i], requested[i]);
        }
        return widths;
    }
    public static int requiredWindowWidth(int tableWidth, int manualWidth, int debugWidth) {
        return Math.max(350, Math.max(tableWidth + 4, Math.max(manualWidth, debugWidth)));
    }
    public static int[] allocate(int[] required, int available) {
        int[] result = required.clone();
        int total = 0; for (int width : result) total += width;
        int extra = Math.max(0, available - total);
        // Keep Angle at its needed width; spread unused width across the other columns.
        for (int i = 0; i < COLUMNS - 1; i++) result[i] += extra / (COLUMNS - 1) + (i < extra % (COLUMNS - 1) ? 1 : 0);
        return result;
    }
    public Dimension preferredLayoutSize(Container parent) {
        Insets insets = parent.getInsets(); int width = insets.left + insets.right;
        for (int col : requiredWidths(parent)) width += col;
        return new Dimension(width, insets.top + insets.bottom + ((parent.getComponentCount() + COLUMNS - 1) / COLUMNS) * ROW_HEIGHT);
    }
    public Dimension minimumLayoutSize(Container parent) { return preferredLayoutSize(parent); }
    public void layoutContainer(Container parent) {
        Insets insets = parent.getInsets();
        int[] widths = allocate(requiredWidths(parent), Math.max(0, parent.getWidth() - insets.left - insets.right));
        int rows = (parent.getComponentCount() + COLUMNS - 1) / COLUMNS;
        if (rows == 0) return;
        int availableHeight = Math.max(0, parent.getHeight() - insets.top - insets.bottom);
        for (int i = 0; i < parent.getComponentCount(); i++) {
            int column = i % COLUMNS, row = i / COLUMNS, x = insets.left;
            for (int c = 0; c < column; c++) x += widths[c];
            int y = insets.top + (int)((long) availableHeight * row / rows);
            int bottom = insets.top + (int)((long) availableHeight * (row + 1) / rows);
            parent.getComponent(i).setBounds(x, y, widths[column], bottom - y);
        }
    }
}
