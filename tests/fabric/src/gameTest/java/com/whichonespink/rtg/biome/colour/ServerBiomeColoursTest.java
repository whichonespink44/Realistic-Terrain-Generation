package com.whichonespink.rtg.biome.colour;

import net.minecraft.gametest.framework.GameTestHelper;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtgtest.colour.ServerBiomeColourChecks;

/**
 * Runs server palette checks with Fabric's real registry synchronisation mixin.
 */
public final class ServerBiomeColoursTest {

    @GameTest
    public void vanillaColourSync(GameTestHelper test) {

        ServerBiomeColourChecks.run(test.getLevel().registryAccess());
        test.succeed();
    }
}
