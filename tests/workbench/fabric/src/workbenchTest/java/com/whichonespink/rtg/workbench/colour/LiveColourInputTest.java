package com.whichonespink.rtg.workbench.colour;

public final class LiveColourInputTest {

    public static void main(String[] args) {

        run();
        System.out.println("Live colour input checks passed.");
    }

    public static void run() {

        for (String text : new String[]{"#BFB755", "BFB755", "#bfb755", "  #BFB755  ", " BFB755 "}) {
            Integer rgb = LiveColourScreen.parseHex(text);
            if (rgb == null || rgb != 0xBFB755) {
                throw new AssertionError("Colour input was lost: " + text);
            }
        }

        for (String text : new String[]{"", "#", "#BFB75", "#BFB7550", "##BFB755", "#BFB75Z"}) {
            if (LiveColourScreen.parseHex(text) != null) {
                throw new AssertionError("Invalid colour accepted: " + text);
            }
        }

        if (LiveColourScreen.parseHex("#000000") != 0 || LiveColourScreen.parseHex("FFFFFF") != 0xFFFFFF) {
            throw new AssertionError("Black and white must remain valid colours");
        }
    }
}
