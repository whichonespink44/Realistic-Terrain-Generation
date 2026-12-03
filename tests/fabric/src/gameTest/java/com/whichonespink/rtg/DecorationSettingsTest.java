package com.whichonespink.rtg;

import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTestHelper;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.BrushOptions;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTreeSettings;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTrees;
import com.whichonespink.rtg.decoration.feature.shrub.Shrubs;
import com.whichonespink.rtg.decoration.feature.tree.TreePlacement;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Checks decoration settings round trips and the typed accessors used by brushes.
 *
 * <p>Exercises the flat saved schema, shared options and family-specific settings, including defaults for absent
 * options. These checks guard saved recipes while settings classes are reorganised.
 */
public final class DecorationSettingsTest {

    public static void verify(GameTestHelper test) {

        JsonObject saved = JsonParser.parseString("""
            {
              "spread": 4, "samples": 16, "minSize": 1, "maxSize": 3,
              "burial": 2, "waterEdge": true,
              "variants": [{"block": "minecraft:cactus", "weight": 100}],
              "minHeight": 2, "maxHeight": 4, "minWidth": 3, "maxWidth": 5,
              "boulderChance": 7,
              "options": {
                "convertSoil": true, "createWater": true, "soil": "minecraft:sand",
                "minAge": 2, "maxAge": 6, "minDepth": 2, "maxDepth": 12,
                "minAttachment": 3, "searchHeight": 8,
                "attachment": "#minecraft:logs", "absorb": true
              }
            }
            """).getAsJsonObject();
        PatchSettings settings = RecipeBook.GSON.fromJson(saved, PatchSettings.class);
        test.assertTrue(saved.equals(RecipeBook.GSON.toJsonTree(settings)), "Saved patch schema is unchanged");
        test.assertTrue(settings.boulder().chance() == 7 && settings.fireflyBush().burial() == 2,
            "Decoration-specific patch settings survive loading");
        BrushOptions options = settings.options();
        test.assertTrue(options.cactus().convertSoil() && options.crop().convertSoil(),
            "The shared saved soil flag reaches both owning decorations");
        test.assertTrue(options.crop().createWater() && options.sugarCane().createWater(),
            "The shared saved irrigation flag reaches both owning decorations");
        test.assertTrue(options.vine().attachment().equals(options.cobweb().attachment())
            && options.cobweb().minAttachment() == 3, "Attachment settings survive loading");
        test.assertTrue(options.aquaticVegetation().minDepth() == 2 && options.sponge().maxDepth() == 12
            && options.sponge().absorb(), "Underwater settings survive loading");

        JsonObject old = saved.deepCopy();
        old.remove("options");
        old.remove("minHeight");
        old.remove("maxHeight");
        old.remove("minWidth");
        old.remove("maxWidth");
        old.remove("boulderChance");
        PatchSettings migrated = RecipeBook.GSON.fromJson(old, PatchSettings.class);
        test.assertTrue(migrated.options().equals(BrushOptions.defaults()), "Absent options retain their defaults");
        test.assertTrue(migrated.minHeight() == 2 && migrated.maxHeight() == 4 && migrated.minWidth() == 3
            && migrated.maxWidth() == 7 && migrated.boulderChance() == 10, "Old dimension defaults are preserved");

        for (String type : PatchBrushes.TYPES.keySet()) {
            Brush brush = PatchBrushes.create(type);
            Brush copy = RecipeBook.GSON.fromJson(RecipeBook.GSON.toJsonTree(brush), Brush.class);
            test.assertTrue(brush.settings(PatchSettings.class).equals(copy.settings(PatchSettings.class)), "Brush settings round-trip: " + type);
            test.assertTrue(brush.settings(PatchSettings.class).hashCode() == copy.settings(PatchSettings.class).hashCode(),
                "Settings retain value equality: " + type);
        }

        JsonObject underwater = JsonParser.parseString("""
            {"spread": 4, "samples": 5, "minSize": 2, "maxSize": 6,
             "minHeight": 1, "maxHeight": 4, "minDepth": 2, "maxDepth": 10,
             "bankReach": 12, "palette": [{"block": "minecraft:oak_log", "weight": 100}]}
            """).getAsJsonObject();
        UnderwaterSettings waterSettings = RecipeBook.GSON.fromJson(underwater, UnderwaterSettings.class);
        test.assertTrue(underwater.equals(RecipeBook.GSON.toJsonTree(waterSettings)),
            "Underwater settings retain their flat saved schema");
        test.assertTrue(waterSettings.placement().bankReach() == 12 && waterSettings.rocks().maxHeight() == 4
                && waterSettings.logs().maxLength() == 6 && waterSettings.roots().minLength() == 2,
            "Underwater settings reach their owning types");
        for (String type : UnderwaterBrushes.TYPES.keySet()) {
            Brush brush = UnderwaterBrushes.create(type);
            Brush copy = RecipeBook.GSON.fromJson(RecipeBook.GSON.toJsonTree(brush), Brush.class);
            test.assertTrue(brush.settings(UnderwaterSettings.class).equals(copy.settings(UnderwaterSettings.class)),
                "Underwater brush settings round-trip: " + type);
        }

        Brush fallenBrush = FallenTrees.create();
        test.assertTrue(fallenBrush.settings(FallenTreeSettings.class) == fallenBrush.settings(FallenTreeSettings.class),
            "Repeated reads reuse prepared settings");
        FallenTreeSettings replacement = new FallenTreeSettings(4, 9, fallenBrush.settings(FallenTreeSettings.class).variants());
        Brush replaced = fallenBrush.withSettings(replacement);
        test.assertTrue(replaced.settings(FallenTreeSettings.class).equals(replacement)
                && replaced.settings(FallenTreeSettings.class) == replaced.settings(FallenTreeSettings.class)
                && replaced.settings(FallenTreeSettings.class) != fallenBrush.settings(FallenTreeSettings.class),
            "Replacement prepares fresh settings once");
        test.assertTrue(replaced.id().equals(fallenBrush.id()) && replaced.name().equals(fallenBrush.name())
                && replaced.type().equals(fallenBrush.type()) && replaced.enabled() == fallenBrush.enabled()
                && replaced.distribution().equals(fallenBrush.distribution()),
            "Settings replacement preserves brush identity and placement");
        test.assertTrue(fallenBrush.settings(FallenTreeSettings.class).minLength() == 3,
            "Settings replacement leaves the original prepared values untouched");
        Brush duplicate = fallenBrush.duplicate();
        test.assertTrue(!duplicate.id().equals(fallenBrush.id())
                && duplicate.settings().equals(fallenBrush.settings())
                && duplicate.settings(FallenTreeSettings.class) != fallenBrush.settings(FallenTreeSettings.class),
            "Duplication retains settings with a fresh identity and prepared values");

        test.assertTrue(fallenBrush.settings(FallenTreeSettings.class).minLength() == 3
                && fallenBrush.settings(FallenTreeSettings.class).maxLength() == 7 && fallenBrush.attempts() == 2
                && fallenBrush.patchScale() == 64 && fallenBrush.patchStrength() == 0,
            "Moved fallen-tree factory retains its defaults");
        Brush treeBrush = TreePlacement.create();
        Brush shrubBrush = Shrubs.create();
        test.assertTrue(treeBrush.attempts() == 8 && treeBrush.patchScale() == 80 && treeBrush.patchStrength() == .5
                && shrubBrush.attempts() == 6 && shrubBrush.patchScale() == 64 && shrubBrush.patchStrength() == .65,
            "Moved tree and shrub factories retain their distributions");
        var filters = new PlacementFilter(70, 140, 2, List.of("minecraft:grass_block"));
        Brush targeted = fallenBrush.target(BrushTarget.LUSH_BANKS).filters(filters);
        Brush edited = targeted.distribution(new BrushDistribution(5, 96, .4))
            .withSettings(new FallenTreeSettings(4, 9, targeted.settings(FallenTreeSettings.class).variants()));
        test.assertTrue(edited.target() == BrushTarget.LUSH_BANKS
                && edited.distribution().filters().equals(filters) && edited.settings(FallenTreeSettings.class).minLength() == 4
                && edited.settings(FallenTreeSettings.class).maxLength() == 9 && edited.attempts() == 5,
            "Fallen-tree edits retain target and filters");
        test.assertTrue(targeted.settings(FallenTreeSettings.class).minLength() == 3 && targeted.attempts() == 2,
            "Brush edits leave the original unchanged");
        for (Brush original : List.of(treeBrush, shrubBrush, fallenBrush, edited)) {
            Brush restored = RecipeBook.GSON.fromJson(RecipeBook.GSON.toJsonTree(original), Brush.class);
            test.assertTrue(original.equals(restored) && original.hashCode() == restored.hashCode(),
                "Extracted brush retains saved value equality");
        }

        JsonObject unknownData = new JsonObject();
        unknownData.addProperty("unused", 7);
        Brush unknown = new Brush("missing", "Missing decoration", "missing:decoration", true, unknownData);
        unknownData.addProperty("unused", 99);
        JsonObject returned = unknown.settings();
        returned.addProperty("unused", 42);
        Brush restoredUnknown = RecipeBook.GSON.fromJson(RecipeBook.GSON.toJsonTree(unknown), Brush.class);
        test.assertTrue(restoredUnknown.settings().get("unused").getAsInt() == 7,
            "Unknown settings survive saving and remain defensively copied");

        Brush unregistered = new Brush("unregistered", "Unregistered", "missing:fallen_tree", true,
            fallenBrush.settings());
        test.assertTrue(unregistered.settings(FallenTreeSettings.class).equals(fallenBrush.settings(FallenTreeSettings.class))
                && unregistered.settings(FallenTreeSettings.class) != unregistered.settings(FallenTreeSettings.class),
            "Unregistered types retain uncached typed decoding");
        test.assertTrue(unknown.normalizedSettings().equals(unknown.settings()),
            "Unknown payloads remain unchanged by normalization");

        JsonObject fallen = JsonParser.parseString("""
            {"minLength": 3, "maxLength": 8, "variants": [{"block": "minecraft:oak_log", "weight": 100}]}
            """).getAsJsonObject();
        FallenTreeSettings fallenSettings = RecipeBook.GSON.fromJson(fallen, FallenTreeSettings.class);
        test.assertTrue(fallen.equals(RecipeBook.GSON.toJsonTree(fallenSettings)), "Fallen-tree schema is unchanged");

        JsonObject invalid = saved.deepCopy();
        invalid.getAsJsonObject("options").addProperty("minDepth", 0);
        boolean rejected = false;
        try {
            RecipeBook.GSON.fromJson(invalid, PatchSettings.class);
        }
        catch (RuntimeException exception) {
            rejected = true;
        }

        test.assertTrue(rejected, "Invalid saved depth remains rejected");
    }
}
