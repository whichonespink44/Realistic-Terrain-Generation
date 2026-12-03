package com.whichonespink.rtg.api.decoration;

import net.minecraft.core.RegistryAccess;

/**
 * Defines prepared behaviour for a custom decoration brush.
 *
 * <p>DecorationFactory creates instances while recipes are decoded. Authoring validation can check
 * registry references through validate before placement begins. Instances may be called concurrently,
 * so keep their settings immutable and don't retain worlds, placement contexts or random sources.
 *
 * <p>Returning false or throwing from place discards queued writes. Once committing starts, a world
 * write failure can leave a partially placed decoration.
 */
public interface CustomDecoration {

    default void validate(RegistryAccess registries) {

    }

    /**
     * False or a callback exception discards queued writes. Commit failures can leave partial writes.
     */
    boolean place(DecorationContext context);
}
