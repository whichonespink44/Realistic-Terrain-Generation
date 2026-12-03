package com.whichonespink.rtg;

import net.minecraft.gametest.framework.GameTestHelper;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.generation.GenerationSeed;

/**
 * Pins generation seed mixing to fixed outputs for labels and coordinates.
 *
 * <p>Includes empty and case-sensitive labels, Unicode text and extreme signed values so changes to hashing or
 * integer overflow can't silently move deterministic decoration choices.
 */
public final class GenerationSeedTest {

    @GameTest
    public void fixedOutputs(GameTestHelper test) {

        // Fixed outputs preserve signed overflow, coordinate mixing and UTF-16 identifier hashing.
        test.assertTrue(GenerationSeed.derive(0L, "", 0, 0) == 0L,
            "Empty identifier and zero inputs");
        test.assertTrue(GenerationSeed.derive(1L, "", 0, 0) == -4658895221043754982L,
            "Empty identifier with a nonzero seed");
        test.assertTrue(GenerationSeed.derive(-1L, "minecraft:plains/trees", -16, 32) == 1647213007569269521L,
            "Negative seed and mixed coordinates");
        test.assertTrue(GenerationSeed.derive(42L, "water/lake-shore", 0, 0) == 8895277725789246612L,
            "Lake shore identifier");
        test.assertTrue(GenerationSeed.derive(42L, "water/bank-width", 0, 0) == -5505062699732455940L,
            "Bank width identifier");
        test.assertTrue(GenerationSeed.derive(42L, "rtg:iceberg-regions-v2", -7, 11) == 441940523944961061L,
            "Iceberg region identifier");
        test.assertTrue(GenerationSeed.derive(42L, "oak", 16, -32) == -2514536743147071192L,
            "Lowercase identifier");
        test.assertTrue(GenerationSeed.derive(42L, "Oak", 16, -32) == -6159704962982195665L,
            "Case-sensitive identifier");
        test.assertTrue(GenerationSeed.derive(Long.MIN_VALUE, "rtg:trees", Integer.MIN_VALUE,
                Integer.MAX_VALUE) == 8841156161124623495L,
            "Minimum seed and extreme coordinates");
        test.assertTrue(GenerationSeed.derive(Long.MAX_VALUE, "rtg:trees", Integer.MAX_VALUE,
                Integer.MIN_VALUE) == 6618435981563621347L,
            "Maximum seed and reversed extremes");
        test.assertTrue(GenerationSeed.derive(-918273645L, "water/bed/deposit/3", -1, -1) == 6722116293936028756L,
            "Negative coordinates on both axes");
        test.assertTrue(GenerationSeed.derive(123L, "caf\u00e9/\ud83c\udf33", 23, -45) == -5698194722106565377L,
            "UTF-16 surrogate pair in identifier");
        test.assertTrue(GenerationSeed.derive(123L, "a\u0000b", -45, 23) == -6140954634490127994L,
            "Embedded null character in identifier");
        test.succeed();
    }
}
