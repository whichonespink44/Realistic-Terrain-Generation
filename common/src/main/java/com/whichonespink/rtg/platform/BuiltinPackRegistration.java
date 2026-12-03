package com.whichonespink.rtg.platform;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Registers RTG's bundled packs through the active loader.
 *
 * <p>Optional data packs remain under world selection control. Required resource packs are enabled when
 * registered, so callers must skip registration when their startup setting disables the feature.</p>
 */
public interface BuiltinPackRegistration {

    boolean optionalDataPack(Identifier id, Component title);

    boolean requiredResourcePack(Identifier id, Component title);
}
