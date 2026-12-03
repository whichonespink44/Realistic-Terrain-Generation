package com.whichonespink.rtg.generation;

import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.platform.BuiltinPacks;

/**
 * Registers the bundled approved-baseline data pack as an optional pack.
 * World selection determines whether it is enabled rather than registration forcing it onto existing saves.
 *
 * <p>The pack must be present in RTG's mod resources. Registration fails immediately if the loader can't find
 * it, instead of leaving the baseline silently unavailable.
 */
public final class ApprovedBaseline {

    public static void register() {

        if (!BuiltinPacks.optionalDataPack(Rtg.id("approved_baseline"),
            Component.translatable("rtg.pack.approved_baseline"))) {
            throw new IllegalStateException("Missing RTG approved baseline pack");
        }
    }

    private ApprovedBaseline() {

    }
}
