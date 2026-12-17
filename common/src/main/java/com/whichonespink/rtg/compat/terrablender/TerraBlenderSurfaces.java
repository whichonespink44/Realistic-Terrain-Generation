package com.whichonespink.rtg.compat.terrablender;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.platform.RtgServerLifecycle;
import com.whichonespink.rtg.surface.mixin.SurfaceRuleSettingsAccessor;
import com.whichonespink.rtg.surface.mixin.SurfaceSequenceSourceAccessor;
import com.whichonespink.rtg.surface.rule.BiomeSurfaceRule;

/**
 * Combines TerraBlender's mod surface rules with RTG's authored surface rules.
 *
 * <p>When TerraBlender is available, startup registration targets RTG noise settings. The same apply method
 * also supports newly compiled settings. It disables TerraBlender's automatic category override before
 * reading the authored rule, preserves that rule for Minecraft biomes, and imports mod namespace rules.
 *
 * <p>For mod biomes with explicit Replace or rock Extend settings, the terrestrial rule receives the
 * native proposal. Unconfigured neighbours continue to use the mod's own blocks.
 *
 * <p>Already wrapped rules aren't wrapped again. A Biomes O' Plenty gravel-beach rule preserves RTG shore
 * heights while retaining gravel surfacing. Reflection keeps TerraBlender optional, but incompatible APIs
 * fail explicitly rather than silently dropping the integration.
 */
public final class TerraBlenderSurfaces {

    private static final boolean AVAILABLE = RtgPlatform.isModLoaded("terrablender");

    public static void register() {

        if (!AVAILABLE) {
            return;
        }

        RtgServerLifecycle.starting(TerraBlenderSurfaces::applyServer);
    }

    private static void applyServer(MinecraftServer server) {

        var biomes = server.registryAccess().lookupOrThrow(Registries.BIOME);
        for (var holder : server.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).listElements().toList()) {
            if (GenerationIdentity.rtg(holder)) {
                apply(holder.value(), biomes);
            }
        }
    }

    public static void apply(NoiseGeneratorSettings settings, HolderGetter<Biome> biomes) {

        if (!AVAILABLE) {
            return;
        }

        synchronized (settings) {
            try {
                var type = Class.forName("terrablender.worldgen.surface.NamespacedSurfaceRuleSource");

                // TerraBlender enables its getter override for every overworld noise generator,
                // including custom biome sources. Disable that override on RTG settings before
                // reading our raw authored rule, otherwise vanilla wins again at live startup.
                var category = Class.forName("terrablender.api.SurfaceRuleManager$RuleCategory");
                Class.forName("terrablender.worldgen.IExtendedNoiseGeneratorSettings")
                    .getMethod("setRuleCategory", category).invoke(settings, new Object[]{null});
                var original = settings.surfaceRule();
                if (type.isInstance(original)) {

                    // Rebinding a world or preview must not nest dispatchers.
                    return;
                }

                var imported = Class.forName("terrablender.api.SurfaceRuleManager")
                    .getMethod("getNamespacedRules", category, SurfaceRules.RuleSource.class)
                    .invoke(null, category.getField("OVERWORLD").get(null), original);
                @SuppressWarnings("unchecked")
                var nativeRules = (Map<String, SurfaceRules.RuleSource>) type.getMethod(
                    "sources").invoke(imported);
                var rules = new HashMap<>(nativeRules);

                // TerraBlender's default minecraft entry is vanilla terrain surfacing, not RTG's.
                // Preserve authored rules and retain native rules for mod namespaces and RTG fallback.
                rules.put("minecraft", original);
                var bop = rules.get("biomesoplenty");
                var gravelBeach = ResourceKey.create(Registries.BIOME,
                    Identifier.fromNamespaceAndPath("biomesoplenty", "gravel_beach"));
                if (bop != null && biomes.get(gravelBeach).isPresent()) {

                    // BOP's native floor rule removes land or inserts water at Y62/63.
                    // Preserve RTG shore heights and retain BOP's gravel surface and filler.
                    var gravel = SurfaceRules.state(Blocks.GRAVEL.defaultBlockState());
                    var beach = SurfaceRules.ifTrue(SurfaceRules.isBiome(biomes, gravelBeach),
                        SurfaceRules.sequence(
                            SurfaceRules.ifTrue(SurfaceRules.ON_FLOOR, gravel),
                            SurfaceRules.ifTrue(SurfaceRules.UNDER_FLOOR, gravel)));
                    rules.put("biomesoplenty", SurfaceRules.sequence(
                        SurfaceRules.ifTrue(SurfaceRules.abovePreliminarySurface(), beach), bop));
                }

                var authored = terrestrialRule(original);
                if (authored != null) {
                    applyTreatments(rules, authored);
                }

                var combined = (SurfaceRules.RuleSource) type
                    .getConstructor(SurfaceRules.RuleSource.class, Map.class)
                    .newInstance(original, Map.copyOf(rules));
                ((SurfaceRuleSettingsAccessor) (Object) settings).rtg$surfaceRule(combined);
            }
            catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Cannot attach TerraBlender surface rules to RTG settings", ex);
            }
        }
    }

    // Coastal and ocean rules precede the terrestrial router in vanilla sequences.
    private static BiomeSurfaceRule terrestrialRule(SurfaceRules.RuleSource source) {

        if (source instanceof BiomeSurfaceRule rule) {
            return rule;
        }

        if (source instanceof SurfaceSequenceSourceAccessor sequence) {
            for (var child : sequence.rtg$sources()) {
                var rule = terrestrialRule(child);
                if (rule != null) {
                    return rule;
                }
            }
        }

        return null;
    }

    private static void applyTreatments(Map<String, SurfaceRules.RuleSource> rules, BiomeSurfaceRule authored) {

        var wrapped = new HashSet<String>();
        for (var entry : authored.book().features().entrySet()) {
            if (!entry.getValue().usesSurfaceRule()) {
                continue;
            }

            String namespace = Identifier.parse(entry.getKey()).getNamespace();
            var nativeRule = rules.get(namespace);
            if (namespace.equals("minecraft") || nativeRule == null || !wrapped.add(namespace)) {
                continue;
            }

            // Use the mod's proposal for this namespace, including untouched biomes and protected blocks.
            rules.put(namespace, new BiomeSurfaceRule(authored.seaLevel(), authored.book(), nativeRule));
        }
    }

    private TerraBlenderSurfaces() {

    }
}
