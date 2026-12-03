package com.whichonespink.rtg.generation.protection;

/**
 * Exposes the per-context protection query used by the native carver hook.
 * CarvingContextMixin delegates it to that context's CarverSurfaceProtection.
 *
 * <p>A true answer skips the carveBlock call. The interface owns no global or thread-local state and
 * doesn't describe noise-cave generation.
 */
public interface CarvingProtection {

    boolean rtg$protect(int x, int y, int z);

    boolean rtg$protect(int x, int y, int z, boolean canyon);
}
