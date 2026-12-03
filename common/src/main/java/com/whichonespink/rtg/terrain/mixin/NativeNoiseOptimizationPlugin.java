package com.whichonespink.rtg.terrain.mixin;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Controls whether the native-noise reuse mixin is installed at startup.
 *
 * <p>The dedicated mixin configuration contains NativeNoiseReuseMixin. This plugin reads
 * {@code rtg.disableNativeNoiseReuse} when that configuration loads and logs the resulting state.
 * Disabling it leaves Minecraft's noise-holder calls unmodified for comparison runs.
 *
 * <p>This is a startup decision, not a world setting. It doesn't toggle reuse in an already running
 * client or server.
 */
public final class NativeNoiseOptimizationPlugin implements IMixinConfigPlugin {

    private boolean enabled;

    @Override
    public void onLoad(String mixinPackage) {

        enabled = !Boolean.getBoolean("rtg.disableNativeNoiseReuse");
        LoggerFactory.getLogger("rtg").info("Native noise reuse: {}",
            enabled ? "enabled" : "disabled");
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {

        return enabled;
    }

    @Override
    public String getRefMapperConfig() {

        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {

    }

    @Override
    public List<String> getMixins() {

        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }
}
