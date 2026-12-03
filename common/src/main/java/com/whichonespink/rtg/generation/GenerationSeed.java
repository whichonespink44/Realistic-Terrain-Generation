package com.whichonespink.rtg.generation;

/**
 * Derives repeatable seeds from a world seed, an entry name and two caller-supplied coordinates.
 * Decoration and surface painters use it to separate their patterns without consuming a shared random stream.
 *
 * <p>The entry's Java characters are mixed in order before the coordinates and final avalanche.
 * Names, coordinate units and arithmetic are part of the generated result, so changing any of them changes
 * the pattern. Callers can pass zero coordinates when they need one seed for a continuous noise field.
 */
public final class GenerationSeed {

    public static long derive(long world, String entry, int x, int z) {

        long h = world;
        for (int i = 0; i < entry.length(); i++) {
            h = (h ^ entry.charAt(i)) * 0x100000001b3L;
        }

        h ^= (long) x * 341873128712L ^ (long) z * 132897987541L;
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        return h ^ (h >>> 27);
    }

    private GenerationSeed() {

    }
}
