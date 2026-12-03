package com.whichonespink.rtg.surface.mixin;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Selects the surface optimization mixins at startup using JVM diagnostic switches.
 * rtg.disableSurfaceRuleOptimization disables every mixin in this plugin's configuration.
 *
 * <p>Separate switches disable biome lookup reuse, constant biome routing and positional random reuse.
 * Accessor mixins are gated with the hooks that require them. These decisions control mixin installation,
 * while the installed scope hooks still decide which surface builds are eligible at runtime.
 */
public final class SurfaceOptimizationPlugin implements IMixinConfigPlugin {

    private boolean enabled;

    @Override
    public void onLoad(String mixinPackage) {

        enabled = !Boolean.getBoolean("rtg.disableSurfaceRuleOptimization");
        LoggerFactory.getLogger("rtg").info("Surface rule traversal optimization: {}",
            enabled ? "enabled" : "disabled");
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {

        if (!enabled) {
            return false;
        }

        if (mixinClassName.endsWith("SurfaceBiomeLookupMixin")) {
            return !Boolean.getBoolean("rtg.disableSurfaceBiomeLookup");
        }

        if (mixinClassName.endsWith("SurfaceBiomeConditionMixin")
            || mixinClassName.endsWith("SurfaceTestAccessor")
            || mixinClassName.endsWith("SurfaceTestPreparationMixin")) {
            return !Boolean.getBoolean("rtg.disableSurfaceRouting");
        }

        if (mixinClassName.endsWith("SurfaceGradientAccessor")
            || mixinClassName.endsWith("SurfaceRandomFactoryAccessor")
            || mixinClassName.endsWith("SurfaceGradientPreparationMixin")) {
            return !Boolean.getBoolean("rtg.disableSurfaceRandomReuse");
        }

        return true;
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
