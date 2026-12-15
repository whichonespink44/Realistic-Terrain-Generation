package com.whichonespink.rtg.decoration.brush;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;

import com.google.gson.JsonObject;

import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.feature.aquaticvegetation.AquaticVegetation;
import com.whichonespink.rtg.decoration.feature.aquaticvegetation.RiverSeagrass;
import com.whichonespink.rtg.decoration.feature.bamboo.Bamboo;
import com.whichonespink.rtg.decoration.feature.boulder.Boulders;
import com.whichonespink.rtg.decoration.feature.boulder.RiverStones;
import com.whichonespink.rtg.decoration.feature.boulder.SlabBoulderSettings;
import com.whichonespink.rtg.decoration.feature.boulder.SlabBoulders;
import com.whichonespink.rtg.decoration.feature.boulder.SubmergedRocks;
import com.whichonespink.rtg.decoration.feature.cactus.Cacti;
import com.whichonespink.rtg.decoration.feature.carpet.Carpets;
import com.whichonespink.rtg.decoration.feature.cobweb.Cobwebs;
import com.whichonespink.rtg.decoration.feature.crop.Crops;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTreeSettings;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTrees;
import com.whichonespink.rtg.decoration.feature.fireflybush.FireflyBushes;
import com.whichonespink.rtg.decoration.feature.flower.Flowers;
import com.whichonespink.rtg.decoration.feature.groundcover.GroundCover;
import com.whichonespink.rtg.decoration.feature.iceberg.IcebergSettings;
import com.whichonespink.rtg.decoration.feature.iceberg.Icebergs;
import com.whichonespink.rtg.decoration.feature.kopje.Kopjes;
import com.whichonespink.rtg.decoration.feature.kopje.RocksideVegetation;
import com.whichonespink.rtg.decoration.feature.leaflitter.LeafLitter;
import com.whichonespink.rtg.decoration.feature.moss.HangingMoss;
import com.whichonespink.rtg.decoration.feature.mushroom.GiantMushrooms;
import com.whichonespink.rtg.decoration.feature.mushroom.Mushrooms;
import com.whichonespink.rtg.decoration.feature.pumpkin.Pumpkins;
import com.whichonespink.rtg.decoration.feature.riverdebris.RiverDebris;
import com.whichonespink.rtg.decoration.feature.shrub.ShrubSettings;
import com.whichonespink.rtg.decoration.feature.shrub.Shrubs;
import com.whichonespink.rtg.decoration.feature.snow.PowderSnowDeposits;
import com.whichonespink.rtg.decoration.feature.snow.PowderSnowSettings;
import com.whichonespink.rtg.decoration.feature.snow.SnowLayers;
import com.whichonespink.rtg.decoration.feature.sponge.Sponges;
import com.whichonespink.rtg.decoration.feature.submergedlog.SubmergedLogs;
import com.whichonespink.rtg.decoration.feature.submergedroot.SubmergedRoots;
import com.whichonespink.rtg.decoration.feature.sugarcane.SugarCane;
import com.whichonespink.rtg.decoration.feature.surfacepatch.SurfacePatches;
import com.whichonespink.rtg.decoration.feature.tree.TreePlacement;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.feature.vine.Vines;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Connects brush type IDs to their placement functions and built-in settings metadata.
 *
 * <p>Built-in entries supply a display name, family, default factory, settings class and material choices.
 * Brush uses that metadata to prepare typed settings, while placement looks up the corresponding function.
 * Family listings preserve registration order for authoring controls.
 *
 * <p>The placer map is separate from the built-in catalogue. Registering a placer alone doesn't add an editor
 * entry or settings decoder. Duplicate IDs are rejected rather than replacing an existing registration.
 */
public final class BrushRegistry {

    public enum Family {

        PATCH, UNDERWATER, OTHER
    }

    public interface Placer {

        boolean place(WorldGenLevel level, BlockPos origin, String biome, Brush settings, Random random);
    }

    public record Entry(String id, String name, Family family, Supplier<Brush> factory, Placer placer,
                        Class<?> settingsType, Supplier<List<String>> materials) {

        public Object decode(JsonObject settings) {

            return RecipeBook.GSON.fromJson(settings, settingsType);
        }
    }

    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();
    private static final Map<String, Placer> PLACERS = new HashMap<>();

    static {
        add(new Entry(Bamboo.ID, Bamboo.NAME, Family.PATCH, Bamboo::create,
            Bamboo::place, PatchSettings.class, Bamboo::materials));
        add(new Entry(SubmergedRocks.ID, SubmergedRocks.NAME, Family.UNDERWATER, SubmergedRocks::create,
            SubmergedRocks::place, UnderwaterSettings.class, List::of));
        add(new Entry(RiverStones.ID, RiverStones.NAME, Family.UNDERWATER, RiverStones::create,
            RiverStones::place, UnderwaterSettings.class, List::of));
        add(new Entry(SubmergedLogs.ID, SubmergedLogs.NAME, Family.UNDERWATER, SubmergedLogs::create,
            SubmergedLogs::place, UnderwaterSettings.class, List::of));
        add(new Entry(SubmergedRoots.ID, SubmergedRoots.NAME, Family.UNDERWATER, SubmergedRoots::create,
            SubmergedRoots::place, UnderwaterSettings.class, List::of));
        add(new Entry(RiverDebris.ID, RiverDebris.NAME, Family.UNDERWATER, RiverDebris::create,
            RiverDebris::place, UnderwaterSettings.class, List::of));
        add(new Entry(RiverSeagrass.ID, RiverSeagrass.NAME, Family.UNDERWATER, RiverSeagrass::create,
            RiverSeagrass::place, UnderwaterSettings.class, List::of));
        add(new Entry("rtg:icebergs", "Icebergs", Family.OTHER, IcebergSettings::brush,
            Icebergs::place, IcebergSettings.class, List::of));
        add(new Entry(PowderSnowDeposits.ID, "Powder Snow Deposits", Family.OTHER, PowderSnowDeposits::create,
            PowderSnowDeposits::place, PowderSnowSettings.class, List::of));
        add(new Entry(SlabBoulders.ID, "Slab Boulders", Family.OTHER, SlabBoulders::create,
            SlabBoulders::place, SlabBoulderSettings.class, List::of));
        add(new Entry("rtg:fallen_trees", "Fallen Trees", Family.OTHER, FallenTrees::create,
            FallenTrees::place, FallenTreeSettings.class, List::of));
        add(new Entry("rtg:shrubs", "Shrubs", Family.OTHER, Shrubs::create,
            Shrubs::place, ShrubSettings.class, List::of));
        add(new Entry("rtg:trees", "Trees", Family.OTHER, TreePlacement::create,
            TreePlacement::place, TreeBrushSettings.class, List::of));
        add(new Entry(Kopjes.ID, "Kopje Outcrops", Family.PATCH, Kopjes::create,
            Kopjes::place, PatchSettings.class, Kopjes::materials));
        add(new Entry("rtg:rockside_trees", "Rockside Trees", Family.OTHER, RocksideVegetation::trees,
            RocksideVegetation::trees, TreeBrushSettings.class, List::of));
        add(new Entry("rtg:rockside_shrubs", "Rockside Shrubs", Family.OTHER, RocksideVegetation::shrubs,
            RocksideVegetation::shrubs, ShrubSettings.class, List::of));
        add(new Entry(GroundCover.ID, GroundCover.NAME, Family.PATCH, GroundCover::create,
            GroundCover::place, PatchSettings.class, GroundCover::materials));
        add(new Entry(Flowers.ID, Flowers.NAME, Family.PATCH, Flowers::create,
            Flowers::place, PatchSettings.class, Flowers::materials));
        add(new Entry(HangingMoss.ID, HangingMoss.NAME, Family.PATCH, HangingMoss::create,
            HangingMoss::place, PatchSettings.class, HangingMoss::materials));
        add(new Entry(GiantMushrooms.ID, GiantMushrooms.NAME, Family.PATCH, GiantMushrooms::create,
            GiantMushrooms::place, PatchSettings.class, GiantMushrooms::materials));
        add(new Entry(Mushrooms.ID, Mushrooms.NAME, Family.PATCH, Mushrooms::create,
            Mushrooms::place, PatchSettings.class, Mushrooms::materials));
        add(new Entry(LeafLitter.ID, LeafLitter.NAME, Family.PATCH, LeafLitter::create,
            LeafLitter::place, PatchSettings.class, LeafLitter::materials));
        add(new Entry(Carpets.ID, Carpets.NAME, Family.PATCH, Carpets::create,
            Carpets::place, PatchSettings.class, Carpets::materials));
        add(new Entry(FireflyBushes.ID, FireflyBushes.NAME, Family.PATCH, FireflyBushes::create,
            FireflyBushes::place, PatchSettings.class, FireflyBushes::materials));
        add(new Entry(Boulders.ID, Boulders.NAME, Family.PATCH, Boulders::create,
            Boulders::place, PatchSettings.class, Boulders::materials));
        add(new Entry(SurfacePatches.ID, SurfacePatches.NAME, Family.PATCH, SurfacePatches::create,
            SurfacePatches::place, PatchSettings.class, SurfacePatches::materials));
        add(new Entry(SugarCane.ID, SugarCane.NAME, Family.PATCH, SugarCane::create,
            SugarCane::place, PatchSettings.class, SugarCane::materials));
        add(new Entry(Pumpkins.ID, Pumpkins.NAME, Family.PATCH, Pumpkins::create,
            Pumpkins::place, PatchSettings.class, Pumpkins::materials));
        add(new Entry(Cacti.ID, Cacti.NAME, Family.PATCH, Cacti::create,
            Cacti::place, PatchSettings.class, Cacti::materials));
        add(new Entry(Crops.ID, Crops.NAME, Family.PATCH, Crops::create,
            Crops::place, PatchSettings.class, Crops::materials));
        add(new Entry(Cobwebs.ID, Cobwebs.NAME, Family.PATCH, Cobwebs::create,
            Cobwebs::place, PatchSettings.class, Cobwebs::materials));
        add(new Entry(Vines.ID, Vines.NAME, Family.PATCH, Vines::create,
            Vines::place, PatchSettings.class, Vines::materials));
        add(new Entry(AquaticVegetation.ID, AquaticVegetation.NAME, Family.PATCH, AquaticVegetation::create,
            AquaticVegetation::place, PatchSettings.class, AquaticVegetation::materials));
        add(new Entry(Sponges.ID, Sponges.NAME, Family.PATCH, Sponges::create,
            Sponges::place, PatchSettings.class, Sponges::materials));
        add(new Entry(SnowLayers.ID, SnowLayers.NAME, Family.PATCH, SnowLayers::create,
            SnowLayers::place, PatchSettings.class, SnowLayers::materials));
    }

    private static void add(Entry entry) {

        if (ENTRIES.putIfAbsent(entry.id(), entry) != null) {
            throw new IllegalArgumentException("Duplicate brush: " + entry.id());
        }

        register(entry.id(), entry.placer());
    }

    public static Entry entry(String id) {

        return ENTRIES.get(id);
    }

    public static Entry require(String id, Family family) {

        Objects.requireNonNull(id);
        Entry entry = ENTRIES.get(id);
        if (entry == null || entry.family() != family) {
            throw new IllegalArgumentException(id);
        }

        return entry;
    }

    public static Map<String, String> types(Family family) {

        var types = new LinkedHashMap<String, String>();
        for (Entry entry : ENTRIES.values()) {
            if (entry.family() == family) {
                types.put(entry.id(), entry.name());
            }
        }

        return Collections.unmodifiableMap(types);
    }

    public static Placer get(String id) {

        return PLACERS.get(id);
    }

    public static void register(String id, Placer placer) {

        if (PLACERS.putIfAbsent(id, placer) != null) {
            throw new IllegalArgumentException("Duplicate brush: " + id);
        }
    }
}
