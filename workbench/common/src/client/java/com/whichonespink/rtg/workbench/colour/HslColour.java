package com.whichonespink.rtg.workbench.colour;

/**
 * Converts between packed RGB colours and the live editor's HSL controls.
 *
 * <p>Hue, saturation and lightness use values from zero to one. Conversion back to RGB wraps hue
 * and clamps saturation and lightness. Saved colours remain ordinary 24-bit RGB values.</p>
 */
final class HslColour {

    private HslColour() {

    }

    static double[] fromRgb(int rgb) {

        double r = ((rgb >> 16) & 255) / 255.0, g = ((rgb >> 8) & 255) / 255.0, b = (rgb & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min, l = (max + min) / 2;
        if (d == 0) {
            return new double[]{0, 0, l};
        }

        double h;
        if (max == r) {
            h = (g - b) / d + (g < b ? 6 : 0);
        }
        else if (max == g) {
            h = (b - r) / d + 2;
        }
        else {
            h = (r - g) / d + 4;
        }

        return new double[]{h / 6, d / (1 - Math.abs(2 * l - 1)), l};
    }

    static int toRgb(double h, double s, double l) {

        h = (h - Math.floor(h)) * 6;
        s = Math.clamp(s, 0, 1);
        l = Math.clamp(l, 0, 1);
        double c = (1 - Math.abs(2 * l - 1)) * s, x = c * (1 - Math.abs(h % 2 - 1)), m = l - c / 2;
        double r = 0, g = 0, b = 0;
        switch ((int) h) {
            case 0:
                r = c;
                g = x;
                break;
            case 1:
                r = x;
                g = c;
                break;
            case 2:
                g = c;
                b = x;
                break;
            case 3:
                g = x;
                b = c;
                break;
            case 4:
                r = x;
                b = c;
                break;
            default:
                r = c;
                b = x;
        }

        return ((int) Math.round((r + m) * 255) << 16) | ((int) Math.round((g + m) * 255) << 8) | (int) Math.round((b + m) * 255);
    }
}
