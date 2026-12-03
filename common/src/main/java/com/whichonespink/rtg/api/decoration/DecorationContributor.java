package com.whichonespink.rtg.api.decoration;


/**
 * Registers custom decoration types through Fabric's rtg-decorations entrypoint.
 *
 * <p>CustomDecorationRegistry invokes each provider during initialization, before recipes are loaded.
 * Register codecs and factories here, without world access. The supplied registrar belongs to this
 * callback and mustn't be retained or passed to another thread.
 *
 * <p>This integration API is experimental.
 */
public interface DecorationContributor {

    void register(DecorationRegistrar decorations);
}
