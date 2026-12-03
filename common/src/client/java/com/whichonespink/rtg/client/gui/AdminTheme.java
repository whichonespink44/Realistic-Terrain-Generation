package com.whichonespink.rtg.client.gui;

/**
 * Defines the opaque colours shared by RTG's settings controls and screens.
 *
 * <p>Named palette colours are reused through role constants such as PANEL and PANEL_TEXT, keeping card
 * backgrounds and their text consistent when the theme changes.
 */
public final class AdminTheme {

    public static final int ALMOND = 0xffede0d4;
    public static final int OAK = 0xffe6ccb2;
    public static final int TAN = 0xffddb892;
    public static final int COPPER = 0xffb08968;
    public static final int COFFEE = 0xff7f5539;
    public static final int TOFFEE = 0xff9c6644;
    public static final int CANVAS = 0xff402b1e;
    public static final int PANEL = TAN;
    public static final int PANEL_TEXT = CANVAS;

    private AdminTheme() {

    }
}
