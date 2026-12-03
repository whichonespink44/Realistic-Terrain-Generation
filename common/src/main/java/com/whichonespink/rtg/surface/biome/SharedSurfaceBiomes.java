package com.whichonespink.rtg.surface.biome;

/**
 * Shares exact surface-biome answers between workers using the same biome source.
 *
 * <p>Each context belongs to one sampler and settings identity pair. Replacing the current context doesn't
 * invalidate references already held by a worker. Striped locks protect the bounded tables, while the caller
 * performs biome selection outside those locks.
 */
final class SharedSurfaceBiomes {

    private static final int STRIPES = 32;
    private static final int SETS = 128;
    private static final int WAYS = 4;
    private volatile Context current;

    private static final class Stripe {

        final long[] keys = new long[SETS * WAYS];
        final String[] values = new String[SETS * WAYS];
        final byte[] next = new byte[SETS];

        synchronized String get(long key, int set) {

            int base = set * WAYS;
            for (int i = base; i < base + WAYS; i++) {
                if (values[i] != null && keys[i] == key) {
                    return values[i];
                }
            }

            return null;
        }

        synchronized void put(long key, int set, String value) {

            int base = set * WAYS;
            for (int i = base; i < base + WAYS; i++) {
                if (values[i] == null || keys[i] == key) {
                    keys[i] = key;
                    values[i] = value;
                    return;
                }
            }

            int slot = base + next[set];
            keys[slot] = key;
            values[slot] = value;
            next[set] = (byte) ((next[set] + 1) % WAYS);
        }
    }

    static final class Context {

        final Object sampler;
        final Object settings;
        private final Stripe[] stripes = new Stripe[STRIPES];

        Context(Object sampler, Object settings) {

            this.sampler = sampler;
            this.settings = settings;
            for (int i = 0; i < stripes.length; i++) {
                stripes[i] = new Stripe();
            }
        }

        String get(long key, int hash) {

            return stripes[hash & (STRIPES - 1)].get(key, (hash >>> 5) & (SETS - 1));
        }

        void put(long key, int hash, String value) {

            stripes[hash & (STRIPES - 1)].put(key, (hash >>> 5) & (SETS - 1), value);
        }
    }

    Context context(Object sampler, Object settings) {

        Context found = current;
        if (found != null && found.sampler == sampler && found.settings == settings) {
            return found;
        }

        return replaceContext(sampler, settings);
    }

    private synchronized Context replaceContext(Object sampler, Object settings) {

        Context found = current;
        if (found == null || found.sampler != sampler || found.settings != settings) {
            found = new Context(sampler, settings);
            current = found;
        }

        return found;
    }
}
