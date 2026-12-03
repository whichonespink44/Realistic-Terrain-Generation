package com.whichonespink.rtg.biome.colour;

import java.util.Locale;

import com.whichonespink.rtg.noise.OpenSimplex2S;

/**
 * Describes a deterministic grass tint pattern sampled from horizontal world coordinates.
 *
 * <p>Noise blends the supplied base colour towards a target using the world and pattern seeds. Scale controls
 * patch size, balance shifts coverage, softness controls transitions and irregularity adds finer detail.
 * Tinting preserves the base alpha channel and returns the base unchanged when variation is disabled.
 *
 * <p>This affects rendered colour only. It doesn't change blocks, grass growth or the stored biome palette.
 */
public record GrassVariation(boolean enabled, String colour, double strength, double scale, double balance,
                             Double softness, Double irregularity, Long patternSeed) {

    public GrassVariation(boolean enabled, String colour, double strength, double scale, double balance) {

        this(enabled, colour, strength, scale, balance, 1.0, 0.0, 0L);
    }

    public GrassVariation {

        softness = softness == null ? 1.0 : softness;
        irregularity = irregularity == null ? 0.0 : irregularity;
        patternSeed = patternSeed == null ? 0L : patternSeed;
        if (!Double.isFinite(softness) || softness < .02 || softness > 1 || !Double.isFinite(irregularity) || irregularity < 0 || irregularity > 1) {
            throw new IllegalArgumentException("Invalid grass noise shape");
        }

        if (colour == null || !colour.matches("#[0-9a-fA-F]{6}") || !Double.isFinite(strength) || strength < 0 || strength > 1 || !Double.isFinite(scale) || scale < 4 || scale > 512 || !Double.isFinite(balance) || balance < 0 || balance > 1) {
            throw new IllegalArgumentException("Invalid grass colour variation");
        }

        colour = colour.toUpperCase(Locale.ROOT);
    }

    public static GrassVariation defaults() {

        return new GrassVariation(false, "#A0AD57", .35, 48, .5);
    }

    public GrassVariation enabled(boolean v) {

        return new GrassVariation(v, colour, strength, scale, balance, softness, irregularity, patternSeed);
    }

    public GrassVariation colour(String v) {

        return new GrassVariation(enabled, v, strength, scale, balance, softness, irregularity, patternSeed);
    }

    public GrassVariation with(int optionIndex, double value) {

        return new GrassVariation(enabled, colour, optionIndex == 0 ? value : strength, optionIndex == 1 ? value : scale, optionIndex == 2 ? value : balance, softness, irregularity, patternSeed);
    }

    public GrassVariation shape(double soft, double edges, long seed) {

        return new GrassVariation(enabled, colour, strength, scale, balance, soft, edges, seed);
    }

    public double value(int optionIndex) {

        if (optionIndex == 0) {
            return strength;
        }
        else if (optionIndex == 1) {
            return scale;
        }
        else {
            return balance;
        }
    }

    public double amount(long seed, double x, double z) {

        seed ^= patternSeed;
        double n = OpenSimplex2S.noise2(seed, x / scale, z / scale);
        if (irregularity > 0) {
            n = (n + irregularity * .5 * OpenSimplex2S.noise2(seed ^ 0x4544474553L, x / scale * 3, z / scale * 3)) / (1 + irregularity * .5);
        }

        double t = .5 + .5 * n + (balance - .5) * 2;
        if (softness != 1) {
            t = .5 + (t - .5) / softness;
        }

        t = Math.clamp(t, 0, 1);
        return strength * t * t * (3 - 2 * t);
    }

    public int tint(int base, int target, long seed, double x, double z) {

        if (!enabled || strength == 0) {
            return base;
        }

        double t = amount(seed, x, z);
        return (base & 0xFF000000) | (channel(base, target, 16, t) << 16) | (channel(base, target, 8, t) << 8) | channel(base, target, 0, t);
    }

    private static int channel(int base, int target, int shift, double t) {

        int a = (base >> shift) & 255, b = (target >> shift) & 255;
        return (int) Math.round(a + (b - a) * t);
    }

    public int rgb() {

        return Integer.parseInt(colour.substring(1), 16);
    }
}
