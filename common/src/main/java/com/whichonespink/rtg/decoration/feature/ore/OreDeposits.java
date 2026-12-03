package com.whichonespink.rtg.decoration.feature.ore;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Applies recipe and biome restrictions to native ore-feature candidates after vanilla has accepted them.
 * The active chunk decoration context supplies the placed-feature ID and recipe policies.
 *
 * <p>The global height cap covers dirt, gravel, granite, diorite and andesite deposits, despite their
 * native ore-feature names. Recipe overrides can't relax that cap. Biome lookup is skipped when every
 * indexed rule accepts the candidate's height.
 *
 * <p>Each worker reuses an immutable policy index for its current recipe book. The book reference is
 * weak, and the index doesn't retain a world.
 */
public final class OreDeposits {

    public record Limit(boolean enabled, int minY, int maxY) {

        public Limit {

            if (minY < -64 || maxY > 319 || minY > maxY) {
                throw new IllegalArgumentException("Invalid deposit Y range");
            }
        }

        public boolean allows(int y) {

            return enabled && y >= minY && y <= maxY;
        }
    }

    public static final Limit UNRESTRICTED = new Limit(true, -64, 319);
    /**
     * Shared cap across every RTG biome, including biomes without an authored recipe.
     */
    public static final int MAX_STONE_DEPOSIT_Y = 60;
    private static final Map<String, Limit> GLOBAL_LIMITS = globalLimits();
    private static final Set<String> WATER_BIOMES = Set.of("minecraft:ocean", "minecraft:deep_ocean",
        "minecraft:cold_ocean", "minecraft:deep_cold_ocean", "minecraft:frozen_ocean", "minecraft:deep_frozen_ocean",
        "minecraft:lukewarm_ocean", "minecraft:deep_lukewarm_ocean", "minecraft:warm_ocean", "minecraft:river",
        "minecraft:frozen_river");
    private static final Map<String, Limit> WATER_LIMITS = waterLimits();

    private static Map<String, Limit> waterLimits() {

        var limits = new TreeMap<String, Limit>();
        for (String id : GLOBAL_LIMITS.keySet()) {
            limits.put(id, new Limit(false, -64, 319));
        }

        return Map.copyOf(limits);
    }

    private static Map<String, Limit> globalLimits() {

        var m = new TreeMap<String, Limit>();
        for (String name : List.of("dirt", "gravel", "granite_upper", "granite_lower", "diorite_upper", "diorite_lower",
            "andesite_upper", "andesite_lower")) {
            m.put("minecraft:ore_" + name, new Limit(true, -64, MAX_STONE_DEPOSIT_Y));
        }

        return Map.copyOf(m);
    }

    public static Map<String, Limit> defaults(String biome) {

        return WATER_BIOMES.contains(biome) ? WATER_LIMITS : GLOBAL_LIMITS;
    }

    public static boolean globallyAllowed(String feature, int y) {

        var limit = GLOBAL_LIMITS.get(feature);
        return limit == null || limit.allows(y);
    }

    public static Limit limit(RecipeBook book, String biome, String feature) {

        return book.recipe(biome).depositLimits().getOrDefault(feature,
            defaults(biome).getOrDefault(feature, UNRESTRICTED));
    }

    public static final class Policy {

        private static final boolean REUSE = !Boolean.getBoolean("rtg.disableOreWorkReuse");
        private final Map<Identifier, Limit> limits;
        private final int minY;
        private final int maxY;

        public Policy(Map<Identifier, Limit> limits) {

            this.limits = Map.copyOf(limits);

            // Heights accepted by every rule need no per-block scan or biome lookup.
            int minimum = Integer.MIN_VALUE;
            int maximum = Integer.MAX_VALUE;
            for (Limit limit : limits.values()) {
                if (!limit.enabled()) {
                    minimum = 1;
                    maximum = 0;
                    break;
                }

                minimum = Math.max(minimum, limit.minY());
                maximum = Math.min(maximum, limit.maxY());
            }

            minY = minimum;
            maxY = maximum;
        }

        public boolean allAllow(int y) {

            if (!REUSE) {
                for (Limit limit : limits.values()) {
                    if (!limit.allows(y)) {
                        return false;
                    }
                }

                return true;
            }

            return y >= minY && y <= maxY;
        }
    }

    private record Prepared(WeakReference<RecipeBook> book, Map<String, Policy> index) {

    }

    private static final ThreadLocal<Prepared> PREPARED = new ThreadLocal<>();

    /**
     * Reuses the worker's index while the recipe book identity matches, without retaining the book or world.
     */
    public static Map<String, Policy> index(RecipeBook book) {

        Prepared prepared = PREPARED.get();
        if (prepared != null && prepared.book().get() == book) {
            return prepared.index();
        }

        var biomes = new HashSet<>(book.biomes().keySet());
        biomes.addAll(WATER_BIOMES);
        var index = new HashMap<String, Map<Identifier, Limit>>();
        for (String biome : biomes) {
            var rules = new HashMap<String, Limit>();
            if (WATER_BIOMES.contains(biome)) {
                rules.putAll(WATER_LIMITS);
            }

            rules.putAll(book.recipe(biome).depositLimits());
            Identifier biomeId = Identifier.parse(biome);
            for (var entry : rules.entrySet()) {
                if (entry.getValue().equals(UNRESTRICTED)) {
                    continue;
                }

                var featureLimits = index.get(entry.getKey());
                if (featureLimits == null) {
                    featureLimits = new HashMap<>();
                    index.put(entry.getKey(), featureLimits);
                }

                featureLimits.put(biomeId, entry.getValue());
            }
        }

        var policies = new HashMap<String, Policy>();
        for (var entry : index.entrySet()) {
            policies.put(entry.getKey(), new Policy(entry.getValue()));
        }

        var result = Map.copyOf(policies);
        PREPARED.set(new Prepared(new WeakReference<>(book), result));
        return result;
    }

    public static boolean allowed(BlockPos pos) {

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null || frame.feature == null) {
            return true;
        }

        if (!frame.generationPolicies.features().restrictStoneDeposits()
            && GLOBAL_LIMITS.containsKey(frame.feature)) {
            return true;
        }

        // Global rejection needs no biome sampling and cannot be relaxed by an old saved override.
        if (!globallyAllowed(frame.feature, pos.getY())) {
            return false;
        }

        var policy = frame.depositLimits.get(frame.feature);
        if (policy == null || policy.allAllow(pos.getY())) {
            return true;
        }

        var biome = frame.level.getBiome(pos).unwrapKey();
        if (biome.isEmpty()) {
            return true;
        }

        var limit = policy.limits.get(biome.get().identifier());
        return limit == null || limit.allows(pos.getY());
    }

    private OreDeposits() {

    }
}
