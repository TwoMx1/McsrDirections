/*
 * Copyright (C) 2026 2Mx
 * SPDX-License-Identifier: GPL-3.0-only
 */
/** Window sizing calculations independent of a particular display. */
public final class WindowSizing {
    public static final int MIN_HEIGHT = 120;
    private WindowSizing() { }
    public static int contentHeight(int title, int table, int manual, int controls, int details, int footer, int scrollbar) {
        return Math.max(MIN_HEIGHT, title + table + manual + controls + details + footer + scrollbar);
    }
    public static int clampHeight(int requested, int available) {
        return Math.max(MIN_HEIGHT, Math.min(requested, Math.max(MIN_HEIGHT, available)));
    }
}
