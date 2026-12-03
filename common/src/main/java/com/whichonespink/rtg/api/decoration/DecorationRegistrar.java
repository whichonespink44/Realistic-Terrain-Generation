package com.whichonespink.rtg.api.decoration;

import com.mojang.serialization.Codec;

import net.minecraft.resources.Identifier;

/**
 * Registers a provider's custom decoration codecs and factories.
 *
 * <p>Identifiers must use the provider's mod namespace and mustn't duplicate another registration or a
 * built-in brush type. The settings codec must preserve supplied fields when encoding its decoded value,
 * since CustomDecorationRegistry rejects settings that the codec silently drops.
 *
 * <p>Registration is only valid on the callback's thread while DecorationContributor.register is running.
 */
public interface DecorationRegistrar {

    <T> void register(Identifier id, Codec<T> settings, DecorationFactory<T> factory);
}
