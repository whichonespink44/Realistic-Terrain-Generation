package com.whichonespink.rtg.decoration.feature.tree;

import java.util.Random;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;
import com.whichonespink.rtg.decoration.feature.tree.settings.RootedTreeSettings;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.feature.tree.species.acacia.TreeAcaciaAbyssinica;
import com.whichonespink.rtg.decoration.feature.tree.species.acacia.TreeAcaciaAbyssinicaMega;
import com.whichonespink.rtg.decoration.feature.tree.species.acacia.TreeAcaciaBucheri;
import com.whichonespink.rtg.decoration.feature.tree.species.bertholletia.TreeBertholletiaExcelsa;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.BetulaPubescensSettings;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.TreeBetulaNigra;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.TreeBetulaPapyrifera;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.TreeBetulaPendula;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.TreeBetulaPendulaSnag;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.TreeBetulaPubescens;
import com.whichonespink.rtg.decoration.feature.tree.species.ceiba.TreeCeibaPentandra;
import com.whichonespink.rtg.decoration.feature.tree.species.ceiba.TreeCeibaRosea;
import com.whichonespink.rtg.decoration.feature.tree.species.cocos.TreeCocosNucifera;
import com.whichonespink.rtg.decoration.feature.tree.species.cupressus.TreeCupressusSempervirens;
import com.whichonespink.rtg.decoration.feature.tree.species.dracaena.TreeDracaenaCinnabari;
import com.whichonespink.rtg.decoration.feature.tree.species.fungus.TreeGiantMushroom;
import com.whichonespink.rtg.decoration.feature.tree.species.juniperus.TreeJuniperusOsteosperma;
import com.whichonespink.rtg.decoration.feature.tree.species.picea.TreePiceaPungens;
import com.whichonespink.rtg.decoration.feature.tree.species.picea.TreePiceaSitchensis;
import com.whichonespink.rtg.decoration.feature.tree.species.pinus.TreePinusMonticola;
import com.whichonespink.rtg.decoration.feature.tree.species.pinus.TreePinusNigra;
import com.whichonespink.rtg.decoration.feature.tree.species.pinus.TreePinusPonderosa;
import com.whichonespink.rtg.decoration.feature.tree.species.pinus.TreePinusPonderosaSnag;
import com.whichonespink.rtg.decoration.feature.tree.species.pinus.TreePinusSylvestris;
import com.whichonespink.rtg.decoration.feature.tree.species.prunus.TreePrunusAccolade;
import com.whichonespink.rtg.decoration.feature.tree.species.prunus.TreePrunusAmanogawa;
import com.whichonespink.rtg.decoration.feature.tree.species.prunus.TreePrunusKanzan;
import com.whichonespink.rtg.decoration.feature.tree.species.prunus.TreePrunusKikuShidareZakura;
import com.whichonespink.rtg.decoration.feature.tree.species.quercus.TreeQuercusFalcata;
import com.whichonespink.rtg.decoration.feature.tree.species.quercus.TreeQuercusNigra;
import com.whichonespink.rtg.decoration.feature.tree.species.quercus.TreeQuercusRobur;
import com.whichonespink.rtg.decoration.feature.tree.species.rhizophora.TreeMangrove;
import com.whichonespink.rtg.decoration.feature.tree.species.rhizophora.TreeRhizophoraMucronata;
import com.whichonespink.rtg.decoration.feature.tree.species.rhizophora.VanillaMangrove;
import com.whichonespink.rtg.decoration.feature.tree.species.salix.TreeSalixMyrtilloides;
import com.whichonespink.rtg.decoration.feature.tree.species.savanna.TreeAdansoniaDigitata;
import com.whichonespink.rtg.decoration.feature.tree.species.savanna.TreeBrachystegiaSpiciformis;
import com.whichonespink.rtg.decoration.feature.tree.species.savanna.TreeQualeaGrandiflora;
import com.whichonespink.rtg.decoration.feature.tree.species.shorea.TreeShorea;

/**
 * Defines selectable tree presets and prepares their generators for brushes and the nursery.
 *
 * <p>Each preset supplies a factory, material palette and default dimensions. Generation configures a fresh
 * species instance, applies any supported root or birch options, and builds into a bounded TreeCanvas.
 * Foliage cleanup and base-end covering happen before the canvas is committed.
 *
 * <p>Presets aren't all scaled in the same way. The native mega-jungle preset delegates to its registered feature
 * instead of using the buffered species path.
 * The enum names also identify tree choices in saved settings.
 */
public enum TreeType {

    SOCOTRA("Socotra / fungal umbrella", "rtg:socotra_pale", 24, 32, .42, TreeDracaenaCinnabari::new),
    VANILLA_MEGA_JUNGLE("Vanilla mega jungle / registered feature", "minecraft:jungle", 10, 31, .32, () -> null),
    QUERCUS_NIGRA("Quercus nigra / tall oak", 0, 24, 34, TreeQuercusNigra::new),
    QUERCUS_FALCATA("Quercus falcata / medium oak", 0, 13, 23, TreeQuercusFalcata::new),
    QUERCUS_ROBUR("Quercus robur / small oak", 0, 7, 12, TreeQuercusRobur::new),
    SLENDER_BIRCH_SPIRE("Slender birch / spire", "minecraft:birch", 22, 30, .78,
        () -> new TreeBetulaPubescens(TreeBetulaPubescens.Shape.SPIRE)),
    SLENDER_BIRCH_LEANING("Slender birch / leaning", "minecraft:birch", 23, 32, .78,
        () -> new TreeBetulaPubescens(TreeBetulaPubescens.Shape.LEANING)),
    @com.google.gson.annotations.SerializedName(value = "SLENDER_BIRCH_SPIRE_LEAFIER", alternate = {"SLENDER_BIRCH_FORKED"})
    SLENDER_BIRCH_SPIRE_LEAFIER("Slender birch / spire - leafier", "minecraft:birch", 22, 30, .78,
        () -> new TreeBetulaPubescens(TreeBetulaPubescens.Shape.SPIRE_LEAFIER)),
    @com.google.gson.annotations.SerializedName(value = "SLENDER_BIRCH_LEANING_LEAFIER", alternate = {"SLENDER_BIRCH_NEAR_BARE"})
    SLENDER_BIRCH_LEANING_LEAFIER("Slender birch / leaning - leafier", "minecraft:birch", 23, 32, .78,
        () -> new TreeBetulaPubescens(TreeBetulaPubescens.Shape.LEANING_LEAFIER)),
    BETULA_PENDULA("Betula pendula / tall birch", 1, 22, 34, TreeBetulaPendula::new),
    BETULA_NIGRA("Betula nigra / medium birch", 1, 12, 21, TreeBetulaNigra::new),
    CUPRESSUS_SEMPERVIRENS("Cupressus sempervirens / small conifer", 1, 7, 11, TreeCupressusSempervirens::new),
    PINUS_PONDEROSA("Pinus ponderosa / tall spruce palette", 2, 22, 34, TreePinusPonderosa::new),
    PICEA_SITCHENSIS("Picea sitchensis / medium spruce", 2, 12, 21, TreePiceaSitchensis::new),
    ACACIA_ABYSSINICA("Acacia abyssinica / flat-top acacia", "minecraft:acacia", 11, 18, .55,
        TreeAcaciaAbyssinica::new),
    ACACIA_ABYSSINICA_MEGA("Acacia abyssinica Mega / broad flat-top acacia", "minecraft:acacia", 19, 28, .55,
        TreeAcaciaAbyssinicaMega::new),
    ACACIA_BUCHERI("Acacia bucheri / small acacia", "minecraft:acacia", 7, 12, .5, TreeAcaciaBucheri::new),
    CEIBA_PENTANDRA("Ceiba pentandra / white silk-cotton tree", "minecraft:dark_oak", 12, 20, .2,
        () -> new TreeCeibaPentandra(13f, 3, .32f, .1f)),
    CEIBA_ROSEA("Ceiba rosea / Spanish pochote", "minecraft:jungle", 12, 22, .2, TreeCeibaRosea::new),
    COCOS_NUCIFERA("Cocos nucifera / coconut palm", "minecraft:jungle", 14, 18, .5, TreeCocosNucifera::new),
    SALIX_MYRTILLOIDES("Salix myrtilloides / swamp willow", "minecraft:oak", 13, 13, .32,
        TreeSalixMyrtilloides::new),
    VANILLA_MANGROVE("Vanilla mangrove / registered feature", "minecraft:mangrove", 7, 14, .32, null),
    RHIZOPHORA_THICKET("Rhizophora mucronata / raised thicket mangrove", "minecraft:mangrove", 13, 19, .25,
        TreeMangrove::thicket),
    RHIZOPHORA_SPREADING("Rhizophora mucronata / spreading glade mangrove", "minecraft:mangrove", 9, 13, .3,
        TreeMangrove::spreading),
    RHIZOPHORA_MUCRONATA("Rhizophora mucronata / Asiatic mangrove", "minecraft:mangrove", 12, 22, .2,
        TreeRhizophoraMucronata::new),
    BETULA_PAPYRIFERA("Betula papyrifera / paper birch", "minecraft:birch", 14, 30, .3, TreeBetulaPapyrifera::new),
    PINUS_NIGRA("Pinus nigra / Austrian pine", "minecraft:spruce", 25, 37, .6, TreePinusNigra::new),
    PINUS_SYLVESTRIS("Pinus sylvestris / weathered Scots pine", "minecraft:spruce", 8, 13, .45,
        TreePinusSylvestris::new),
    PINUS_MONTICOLA("Pinus monticola / mountain pine", "minecraft:spruce", 7, 15, .25, TreePinusMonticola::new),
    PICEA_PUNGENS("Picea pungens / Colorado spruce", "minecraft:spruce", 8, 24, .3, TreePiceaPungens::new),
    PRUNUS_ACCOLADE("Prunus Accolade / airy cherry", "minecraft:cherry", 8, 12, .30,
        TreePrunusAccolade::new),
    PRUNUS_AMANOGAWA("Prunus Amanogawa / upright cherry", "minecraft:cherry", 10, 15, .20,
        TreePrunusAmanogawa::new),
    PRUNUS_KANZAN("Prunus Kanzan / spreading cherry", "minecraft:cherry", 9, 14, .30,
        TreePrunusKanzan::new),
    PRUNUS_KIKU_SHIDARE_ZAKURA("Prunus Kiku-shidare-zakura / weeping cherry", "minecraft:cherry", 7, 10, .35,
        TreePrunusKikuShidareZakura::new),
    BETULA_PENDULA_SNAG("Betula pendula / broken snag", "minecraft:birch", 9, 16, .5,
        TreeBetulaPendulaSnag::new),
    PINUS_PONDEROSA_SNAG("Pinus ponderosa / broken pine snag", "minecraft:spruce", 10, 20, .35,
        TreePinusPonderosaSnag::new),
    GIANT_BROWN_MUSHROOM("Giant brown mushroom / flat cap", "rtg:mushroom_brown", 4, 7, .32,
        () -> new TreeGiantMushroom(false)),
    GIANT_RED_MUSHROOM("Giant red mushroom / domed cap", "rtg:mushroom_red", 4, 7, .32,
        () -> new TreeGiantMushroom(true)),
    JUNIPERUS_OSTEOSPERMA("Juniperus osteosperma / twisted mesa juniper", "minecraft:spruce", 7, 11, .4,
        TreeJuniperusOsteosperma::new),
    ADANSONIA_DIGITATA("Adansonia digitata / baobab", "minecraft:acacia", 14, 23, .55, TreeAdansoniaDigitata::new),
    QUALEA_GRANDIFLORA("Qualea grandiflora / crooked cerrado tree", "minecraft:oak", 8, 12, .4, TreeQualeaGrandiflora::new),
    BRACHYSTEGIA_SPICIFORMIS("Brachystegia spiciformis / miombo tree", "minecraft:oak", 12, 18, .45, TreeBrachystegiaSpiciformis::new),
    SHOREA_EMERGENT("Shorea / rainforest emergent", "minecraft:jungle", 28, 38, .60, TreeShorea::new),
    SHOREA_UNDERSTOREY("Shorea / young canopy tree", "minecraft:jungle", 11, 18, .38, TreeShorea::new);
    public final String label, palette;
    public final int min, max;
    public final double defaultTrunkShare;
    private final Supplier<TreeGenerator> factory;

    TreeType(String label, int palette, int min, int max, Supplier<TreeGenerator> factory) {

        this(label, TreePalette.legacy(palette), min, max, .32, factory);
    }

    TreeType(String label, String palette, int min, int max, double share, Supplier<TreeGenerator> factory) {

        this.label = label;
        this.palette = palette;
        this.min = min;
        this.max = max;
        this.defaultTrunkShare = share;
        this.factory = factory;
    }

    public static TreeType select(int species, int height) {

        if (species == 0) {
            if (height >= 24) {
                return QUERCUS_NIGRA;
            }
            else if (height >= 13) {
                return QUERCUS_FALCATA;
            }
            else {
                return QUERCUS_ROBUR;
            }
        }

        if (species == 1) {
            if (height >= 22) {
                return BETULA_PENDULA;
            }
            else if (height >= 12) {
                return BETULA_NIGRA;
            }
            else {
                return CUPRESSUS_SEMPERVIRENS;
            }
        }

        if (height >= 22) {
            return PINUS_PONDEROSA;
        }
        else if (height >= 12) {
            return PICEA_SITCHENSIS;
        }
        else {
            return CUPRESSUS_SEMPERVIRENS;
        }
    }

    /**
     * Extra substrates are specific to these generators. Ordinary forest trees keep their existing rules.
     */
    public boolean acceptsGround(net.minecraft.world.level.block.state.BlockState state) {

        return (this == SOCOTRA && state.is(Blocks.MYCELIUM)) || TreeWorldAccess.soil(state)
            || (this == COCOS_NUCIFERA && state.is(net.minecraft.tags.BlockTags.SAND))
            || (this == RHIZOPHORA_MUCRONATA && state.is(Blocks.MUD))
            || ((mangroveShape() || this == VANILLA_MANGROVE)
            && (state.is(Blocks.MUD) || state.is(Blocks.MUDDY_MANGROVE_ROOTS)));
    }

    public boolean nativeFeature() {

        return this == VANILLA_MEGA_JUNGLE || this == VANILLA_MANGROVE;
    }

    public boolean mangroveShape() {

        return this == RHIZOPHORA_THICKET || this == RHIZOPHORA_SPREADING;
    }

    public boolean mushroom() {

        return this == GIANT_BROWN_MUSHROOM || this == GIANT_RED_MUSHROOM;
    }

    public boolean cherry() {

        return this == PRUNUS_ACCOLADE || this == PRUNUS_AMANOGAWA || this == PRUNUS_KANZAN || this == PRUNUS_KIKU_SHIDARE_ZAKURA;
    }

    public boolean hasFoliage() {

        return this != BETULA_PENDULA_SNAG && this != PINUS_PONDEROSA_SNAG;
    }

    public boolean slenderOptions() {

        return this == SLENDER_BIRCH_SPIRE_LEAFIER || this == SLENDER_BIRCH_LEANING_LEAFIER;
    }

    public double maxTrunkShare() {

        return name().startsWith("SLENDER_BIRCH_") ? .9 : .6;
    }

    public boolean acacia() {

        return this == ACACIA_ABYSSINICA || this == ACACIA_ABYSSINICA_MEGA || this == ACACIA_BUCHERI;
    }

    public boolean ceiba() {

        return this == CEIBA_PENTANDRA || this == CEIBA_ROSEA;
    }

    public int nurseryRadius(int height, double share) {

        if (mushroom()) {
            return 4;
        }

        if (this == SOCOTRA) {
            return (int) Math.ceil(height * .70) + 3;
        }
        else if (cherry()) {
            return Math.max(14,
                (int) Math.ceil(height * .65) + 4);
        }
        else if (this == RHIZOPHORA_MUCRONATA) {
            return Math.max(16,
                (int) Math.ceil(height * share) + 3);
        }
        else if (ceiba()) {
            return Math.max(16,
                (int) Math.ceil(height * share * .75) + 3);
        }
        else if (acacia()) {
            return Math.max(14,
                height - Math.max(4, (int) Math.round(height * share)) + 6);
        }
        else {
            return 14;
        }
    }

    public boolean rootedOptions() {

        return this == CEIBA_PENTANDRA || this == RHIZOPHORA_MUCRONATA;
    }

    public Result generateNursery(WorldGenLevel world, BlockPos origin, String material, int height, double share,
                                  Random random, boolean leavesEnabled, BetulaPubescensSettings settings,
                                  RootedTreeSettings roots) {

        return generate(world, origin, material, height, share, random, nurseryRadius(height, share), leavesEnabled,
            settings, roots);
    }

    public Result generateNursery(WorldGenLevel world, BlockPos origin, String material, int height, double share,
                                  Random random) {

        return generate(world, origin, material, height, share, random, nurseryRadius(height, share));
    }

    public Result generateNursery(WorldGenLevel world, BlockPos origin, String material, int height, double share,
                                  Random random, boolean leavesEnabled) {

        return generate(world, origin, material, height, share, random, nurseryRadius(height, share), leavesEnabled);
    }

    public Result generateNursery(WorldGenLevel world, BlockPos origin, String material, int height, double share,
                                  Random random, boolean leavesEnabled, BetulaPubescensSettings settings) {

        return generate(world, origin, material, height, share, random, nurseryRadius(height, share), leavesEnabled,
            settings);
    }

    public record Result(boolean success, String reason, int blocks) {

    }

    public Result generate(WorldGenLevel world, BlockPos origin, int material, int height, double trunkShare,
                           Random random) {

        return generate(world, origin, TreePalette.legacy(material), height, trunkShare, random);
    }

    public Result generate(WorldGenLevel world, BlockPos origin, String material, int height, double trunkShare,
                           Random random) {

        return generate(world, origin, material, height, trunkShare, random, 14);
    }

    private Result generate(WorldGenLevel world, BlockPos origin, String material, int height, double trunkShare,
                            Random random, int radius) {

        return generate(world, origin, material, height, trunkShare, random, radius, true);
    }

    private Result generate(WorldGenLevel world, BlockPos origin, String material, int height, double trunkShare,
                            Random random, int radius, boolean leavesEnabled) {

        return generate(world, origin, material, height, trunkShare, random, radius, leavesEnabled,
            BetulaPubescensSettings.defaults());
    }

    private Result generate(WorldGenLevel world, BlockPos origin, String material, int height, double trunkShare,
                            Random random, int radius, boolean leavesEnabled, BetulaPubescensSettings settings) {

        return generate(world, origin, material, height, trunkShare, random, radius, leavesEnabled, settings, null);
    }

    private Result generate(WorldGenLevel world, BlockPos origin, String material, int height, double trunkShare,
                            Random random, int radius, boolean leavesEnabled, BetulaPubescensSettings settings,
                            RootedTreeSettings roots) {

        return generate(world, origin, material, height, trunkShare, random, radius, leavesEnabled, settings, roots,
            null, null);
    }

    public Result generateBrush(WorldGenLevel world, BlockPos origin,
                                TreeBrushSettings.Variant variant, int height,
                                Random random) {

        return generate(world, origin, variant.palette(), height, variant.trunkShare(), random,
            nurseryRadius(height, variant.trunkShare()), variant.leaves(), variant.slender(), variant.roots(),
            variant.woodBlock(), variant.foliageBlock());
    }

    private Result generate(WorldGenLevel world, BlockPos origin, String material, int height, double trunkShare,
                            Random random, int radius, boolean leavesEnabled, BetulaPubescensSettings settings,
                            RootedTreeSettings roots, String woodBlock, String foliageBlock) {

        if (this == VANILLA_MEGA_JUNGLE) {
            return TreeBertholletiaExcelsa.generate(world, origin, random);
        }

        if (this == VANILLA_MANGROVE) {
            return VanillaMangrove.generate(world, origin, random);
        }

        if (!acceptsGround(TreeWorldAccess.state(world, origin.below()))) {
            return new Result(false, "Unsuitable soil", 0);
        }

        var tree = factory.get();
        int trunk = Math.max(4, (int) Math.round(height * trunkShare));
        if (rootedOptions() && roots != null) {
            trunk = roots.minRootHeight() + random.nextInt(roots.maxRootHeight() - roots.minRootHeight() + 1);
            if (this == CEIBA_PENTANDRA) {
                tree = new TreeCeibaPentandra(roots.branchLength(), 3, .32f, .1f);
            }
            else {
                tree = new TreeRhizophoraMucronata(3, 4, roots.branchLength(), .32f, .1f);
            }

            radius = Math.max(radius, Math.max(roots.branchLength() + 6, roots.maxRootHeight() * 2 + 3));
        }

        if (this == SOCOTRA) {
            tree.setNoLeaves(!leavesEnabled);
        }

        if (slenderOptions() && tree instanceof TreeBetulaPubescens birch) {
            birch.settings(settings);
        }

        TreePalette palette;
        try {
            palette = TreePalette.get(material).materials(woodBlock, foliageBlock);
        }
        catch (IllegalArgumentException ex) {
            return new Result(false, "Unavailable or unsuitable tree material", 0);
        }

        boolean barkThroughout = mangroveShape() || this == SHOREA_EMERGENT || this == SHOREA_UNDERSTOREY
            || this == JUNIPERUS_OSTEOSPERMA || this == PINUS_SYLVESTRIS || this == ADANSONIA_DIGITATA
            || this == QUALEA_GRANDIFLORA || this == BRACHYSTEGIA_SPICIFORMIS || cherry()
            || this == SLENDER_BIRCH_SPIRE_LEAFIER || this == SLENDER_BIRCH_LEANING_LEAFIER;
        var timber = (barkThroughout ? palette.wood() : palette.log()).defaultBlockState();
        tree.setLogBlock(timber).setBranchBlock(timber).setLeavesBlock(palette.leaves());
        if (cherry()) {
            trunk = Math.min(height - 3, Math.max(2, (int) Math.round(height * trunkShare)));
        }

        tree.setTrunkSize(trunk);
        tree.setCrownSize((ceiba() || this == RHIZOPHORA_MUCRONATA) ? height : Math.max(3, height - trunk));
        if (this == PINUS_NIGRA) {
            tree.setTrunkSize(height);
            tree.setCrownSize(Math.min(height - 3, Math.max(3, height - trunk)));
        }

        if (mushroom()) {
            tree.setTrunkSize(height);
            tree.setCrownSize(0);
            tree.setNoLeaves(!leavesEnabled);
        }

        int depth;
        if (this == RHIZOPHORA_MUCRONATA) {
            depth = 14;
        }
        else if (ceiba()) {
            depth = 8;
        }
        else if (mangroveShape()) {
            depth = 4;
        }
        else {
            depth = 3;
        }

        int ceiling;
        if (this == PINUS_MONTICOLA) {
            ceiling = height * 4 + 4;
        }
        else if ((ceiba() || this == RHIZOPHORA_MUCRONATA)) {
            ceiling = 80;
        }
        else {
            ceiling = 60;
        }

        var canvas = new TreeCanvas(world, origin, radius, depth, ceiling,
            this == SOCOTRA ? 32000 : 16000);
        canvas.groundPredicate(this::acceptsGround);
        if (woodBlock != null || !palette.log().defaultBlockState().is(BlockTags.LOGS)) {
            canvas.protectTrunkMaterial(palette.log(), palette.foliage());
        }

        if (!tree.generate(canvas, random, origin)) {
            return new Result(false, "Generator rejected geometry", canvas.size());
        }

        if (leavesEnabled && this == PINUS_NIGRA) {
            canvas.connectUnsupportedLeaves(palette.leaves());
        }

        if (slenderOptions() && settings.foliageAmount() != 1) {
            canvas.trimUnsupportedLeaves();
        }

        if (!leavesEnabled) {
            canvas.removeFoliage(palette.foliage());
        }

        if (this == SALIX_MYRTILLOIDES) {
            canvas.trimUnsupportedLeaves();
        }

        if (!mushroom()) {
            canvas.coverExposedBaseEnds(palette.log(), palette.wood(), trunk);
        }

        if (leavesEnabled && palette.log() == Blocks.PALE_OAK_LOG && woodBlock == null
            && world.getBiome(origin).is(Biomes.PALE_GARDEN)) {
            canvas.addCreakingHeart(random);
        }

        if (canvas.commit()) {
            return new Result(true, "Generated", canvas.size());
        }
        else {
            return new Result(false,
                "Bounds or block conflict; see log", canvas.size());
        }
    }
}
