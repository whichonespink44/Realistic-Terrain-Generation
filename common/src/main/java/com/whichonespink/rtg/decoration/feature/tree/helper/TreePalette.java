package com.whichonespink.rtg.decoration.feature.tree.helper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeType;

/**
 * Separates a tree's log, bark and foliage materials from its procedural shape.
 * The catalogue discovers matching registered log, wood and leaf families, including modded blocks,
 * and adds explicit Nether families. Tree-specific choices also include Socotra and ice palettes.
 *
 * <p>The catalogue is built lazily and refreshed when the registered block count changes. Saved numeric
 * palette choices are normalised to their original families. Missing palette IDs fail explicitly.
 *
 * <p>Material overrides can replace timber or foliage without changing the palette ID. Stripped logs
 * resolve their matching wood blocks for bark coverage. Missing,
 * air, fluid-containing and block-entity materials are rejected before generation.
 */
public record TreePalette(String id, Block log, Block wood, Block foliage) {

    public String label() {

        return foliage == Blocks.AIR ? wood.getName().getString() : wood.getName().getString() + " / " + foliage.getName().getString();
    }

    public BlockState leaves() {

        var blockState = foliage.defaultBlockState();
        return blockState.hasProperty(LeavesBlock.DISTANCE) ? blockState.setValue(LeavesBlock.DISTANCE, 1) : blockState;
    }

    public static String legacy(int i) {

        return switch (i) {
            case 0 -> "minecraft:oak";
            case 1 -> "minecraft:birch";
            case 2 -> "minecraft:spruce";
            default -> throw new IllegalArgumentException("Unknown old palette");
        };
    }

    public static String normalize(String id) {

        if (id == null) {
            return legacy(0);
        }

        return switch (id) {
            case "0" -> legacy(0);
            case "1" -> legacy(1);
            case "2" -> legacy(2);
            default -> id;
        };
    }

    private record Catalogue(int blockCount, List<TreePalette> all, Map<String, TreePalette> byId) {

    }

    private static volatile Catalogue cached;

    // Lazy publication includes other mods' registered blocks. An early lookup is invalidated
    // if more blocks are subsequently registered. The frozen built-in registry is stable.
    private static Catalogue catalogue() {

        var c = cached;
        int count = BuiltInRegistries.BLOCK.size();
        if (c != null && c.blockCount() == count) {
            return c;
        }

        synchronized (TreePalette.class) {
            c = cached;
            if (c == null || c.blockCount() != count) {
                var all = discover();
                var byId = new LinkedHashMap<String, TreePalette>();
                for (var palette : all) {
                    byId.putIfAbsent(palette.id(), palette);
                }

                for (var p : iceTrees()) {
                    byId.putIfAbsent(p.id(), p);
                }

                for (var p : mushrooms()) {
                    byId.putIfAbsent(p.id(), p);
                }

                for (var p : socotra()) {
                    byId.putIfAbsent(p.id(), p);
                }

                cached = c = new Catalogue(count, all, Map.copyOf(byId));
            }

            return c;
        }
    }

    public static List<TreePalette> all() {

        return catalogue().all();
    }

    private static List<TreePalette> discover() {

        var blocks = new TreeMap<String, Block>();
        for (var block : BuiltInRegistries.BLOCK) {
            blocks.put(BuiltInRegistries.BLOCK.getKey(block).toString(), block);
        }

        var result = new ArrayList<TreePalette>();
        for (var entry : blocks.entrySet()) {
            if (!entry.getKey().endsWith("_leaves")) {
                continue;
            }

            String family = entry.getKey().substring(0, entry.getKey().length() - 7);
            var wood = blocks.get(family + "_wood");
            var log = blocks.get(family + "_log");
            if (wood != null && log != null) {
                result.add(new TreePalette(family, log, wood, entry.getValue()));
            }
        }

        result.add(
            new TreePalette("minecraft:crimson", Blocks.CRIMSON_STEM, Blocks.CRIMSON_HYPHAE, Blocks.NETHER_WART_BLOCK));
        result.add(
            new TreePalette("minecraft:warped", Blocks.WARPED_STEM, Blocks.WARPED_HYPHAE, Blocks.WARPED_WART_BLOCK));
        result.sort(Comparator.comparing(TreePalette::id));
        return List.copyOf(result);
    }

    public static List<TreePalette> forTree(TreeType tree) {

        if (tree.mushroom()) {
            return List.of(get(tree.palette));
        }

        if (tree == TreeType.SOCOTRA) {
            return socotra();
        }
        else if (tree == TreeType.VANILLA_MEGA_JUNGLE) {
            return List.of(
                get("minecraft:jungle"));
        }
        else {
            List<TreePalette> choices = new ArrayList<>(all());
            choices.addAll(iceTrees());
            return List.copyOf(choices);
        }
    }

    private static List<TreePalette> mushrooms() {

        return List.of(
            new TreePalette("rtg:mushroom_brown", Blocks.MUSHROOM_STEM, Blocks.MUSHROOM_STEM,
                Blocks.BROWN_MUSHROOM_BLOCK),
            new TreePalette("rtg:mushroom_red", Blocks.MUSHROOM_STEM, Blocks.MUSHROOM_STEM,
                Blocks.RED_MUSHROOM_BLOCK));
    }

    private static List<TreePalette> socotra() {

        return List.of(
            new TreePalette("rtg:socotra_pale", Blocks.MUSHROOM_STEM, Blocks.MUSHROOM_STEM, Blocks.MOSS_BLOCK),
            new TreePalette("rtg:socotra_brown", Blocks.BROWN_MUSHROOM_BLOCK, Blocks.BROWN_MUSHROOM_BLOCK,
                Blocks.MOSS_BLOCK),
            new TreePalette("rtg:socotra_flowering", Blocks.MUSHROOM_STEM, Blocks.MUSHROOM_STEM,
                Blocks.PALE_MOSS_BLOCK));
    }

    private static List<TreePalette> iceTrees() {

        return List.of(new TreePalette("rtg:ice_tree", Blocks.PACKED_ICE, Blocks.PACKED_ICE, Blocks.ICE),
            new TreePalette("rtg:blue_ice_tree", Blocks.BLUE_ICE, Blocks.BLUE_ICE, Blocks.PACKED_ICE));
    }

    /**
     * Applies material overrides, pairing stripped logs with registered bark blocks where available.
     */
    public TreePalette materials(String woodId, String foliageId) {

        if (woodId == null && foliageId == null) {
            return this;
        }

        Block timber = woodId == null ? null : material(woodId);
        Block canopy = foliageId == null ? foliage : material(foliageId);
        if (timber == null) {
            return new TreePalette(id, log, wood, canopy);
        }

        return new TreePalette(id, timber, strippedWood(timber), canopy);
    }

    private static Block strippedWood(Block timber) {

        Identifier key = BuiltInRegistries.BLOCK.getKey(timber);
        String path = key.getPath();
        if (!path.startsWith("stripped_")) {
            return timber;
        }

        String barkPath;
        if (path.endsWith("_log")) {
            barkPath = path.substring(0, path.length() - 4) + "_wood";
        }
        else if (path.endsWith("_stem")) {
            barkPath = path.substring(0, path.length() - 5) + "_hyphae";
        }
        else {
            return timber;
        }

        Identifier barkKey = Identifier.fromNamespaceAndPath(key.getNamespace(), barkPath);
        if (!BuiltInRegistries.BLOCK.containsKey(barkKey)) {
            return timber;
        }

        Block bark = BuiltInRegistries.BLOCK.getValue(barkKey);
        BlockState state = bark.defaultBlockState();
        if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
            return timber;
        }

        return bark;
    }

    private static Block material(String id) {

        var key = net.minecraft.resources.Identifier.parse(id);
        if (!BuiltInRegistries.BLOCK.containsKey(key)) {
            throw new IllegalArgumentException("Missing tree material: " + id);
        }

        var block = BuiltInRegistries.BLOCK.getValue(key);
        var state = block.defaultBlockState();
        if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
            throw new IllegalArgumentException("Unsuitable tree material: " + id);
        }

        return block;
    }

    public static TreePalette get(String id) {

        String n = normalize(id);
        var palette = catalogue().byId().get(n);
        if (palette == null) {
            throw new IllegalArgumentException("Tree palette is no longer registered: " + n);
        }

        return palette;
    }
}
