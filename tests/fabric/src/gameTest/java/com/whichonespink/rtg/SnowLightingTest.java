package com.whichonespink.rtg;

import com.mojang.blaze3d.vertex.QuadInstance;

import com.whichonespink.rtg.client.SnowLighting;

import net.minecraft.client.Minecraft;

import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import org.joml.Vector3f;

/**
 * Exercises the transformed renderer, including unchanged light coordinates and full blocks.
 */
public final class SnowLightingTest {

    public static void run(Minecraft client) {

        boolean enabled = SnowLighting.enabled;
        try {
            for (int layers = 1; layers <= 8; layers++) {
                check(Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers), layers / 8.0f,
                    layers < 8);
            }

            check(Blocks.SNOW_BLOCK.defaultBlockState(), 1.0f, false);
            check(Blocks.STONE.defaultBlockState(), 1.0f, false);
            if (FabricLoader.getInstance().isModLoaded("sodium")) {
                SodiumSnowLightingTest.run();
            }
        }
        finally {
            SnowLighting.enabled = enabled;
        }

        System.out.println("SNOW LIGHTING PASS: layers 1-7, full blocks, toggle and preserved vertex light");
    }

    private static void check(BlockState state, float height, boolean partialSnow) {

        var level = new Fixture(state);
        var material = new BakedQuad.MaterialInfo(null, null, null, -1, true, 0);
        var quad = new BakedQuad(new Vector3f(0, height, 0), new Vector3f(0, height, 1),
            new Vector3f(1, height, 1), new Vector3f(1, height, 0), 0, 0, 0, 0, Direction.UP, material);
        var baseline = new QuadInstance();
        var corrected = new QuadInstance();
        SnowLighting.enabled = false;
        new BlockModelLighter().prepareQuadAmbientOcclusion(level, state, BlockPos.ZERO, quad, baseline);
        SnowLighting.enabled = true;
        new BlockModelLighter().prepareQuadAmbientOcclusion(level, state, BlockPos.ZERO, quad, corrected);
        boolean changed = false;
        for (int vertex = 0; vertex < 4; vertex++) {
            require(baseline.getLightCoords(vertex) == corrected.getLightCoords(vertex), "vertex light preserved");
            if (partialSnow) {
                require(corrected.getColor(vertex) == ARGB.gray(level.cardinalLighting().up()), "AO removed");
                changed |= baseline.getColor(vertex) != corrected.getColor(vertex);
            }
            else {
                require(baseline.getColor(vertex) == corrected.getColor(vertex), "full block shading preserved");
            }
        }

        require(!partialSnow || changed, "fixture exercised actual ambient darkening");
    }

    static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    record Fixture(BlockState centre) implements BlockAndTintGetter {

        @Override
        public BlockState getBlockState(BlockPos pos) {

            if (pos.equals(BlockPos.ZERO)) {
                return centre;
            }

            if (pos.getX() > 0 || pos.getY() < 0) {
                return Blocks.STONE.defaultBlockState();
            }

            return Blocks.AIR.defaultBlockState();
        }

        @Override
        public int getBrightness(LightLayer layer, BlockPos pos) {

            return Math.floorMod(pos.getX() * 3 + pos.getZ() * 5 + layer.ordinal() * 7, 16);
        }

        @Override
        public CardinalLighting cardinalLighting() {

            return CardinalLighting.DEFAULT;
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {

            return -1;
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {

            return null;
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {

            return Fluids.EMPTY.defaultFluidState();
        }

        @Override
        public LevelLightEngine getLightEngine() {

            throw new AssertionError("Fixture supplies brightness directly");
        }

        @Override
        public int getHeight() {

            return 384;
        }

        @Override
        public int getMinY() {

            return -64;
        }
    }
}
