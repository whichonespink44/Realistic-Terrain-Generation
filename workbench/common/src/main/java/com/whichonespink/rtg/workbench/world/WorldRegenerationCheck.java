package com.whichonespink.rtg.workbench.world;

import java.io.IOException;

import com.mojang.serialization.Dynamic;

import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;

/**
 * Checks an offline save's compatibility and RTG generator identity before regeneration.
 *
 * <p>The seed and generator settings come from the save's world-generation data, not its
 * name or a saved authoring draft. Worlds needing a normal upgrade or repair are rejected,
 * as are vanilla and nursery worlds. The caller holds the save access lock.</p>
 */
public final class WorldRegenerationCheck {

    public static long seed(LevelStorageAccess access) throws IOException {

        var summary = access.fixAndGetSummary();
        if (summary.isDisabled() || !summary.isCompatible() || summary.requiresManualConversion() || summary.requiresFileFixing() || summary.isDowngrade() || summary.shouldBackup()) {
            throw new IllegalStateException("Open/upgrade this world normally before using Workbench regeneration");
        }

        var root = access.getLevelPath(LevelResource.ROOT).toRealPath();
        var file = root.resolve("data/minecraft/world_gen_settings.dat");
        if (!file.toRealPath().startsWith(root)) {
            throw new IllegalStateException("World generation settings escape save directory");
        }

        var data = new Dynamic<>(NbtOps.INSTANCE, NbtIo.readCompressed(file, NbtAccounter.create(16L * 1024 * 1024)));
        var generation = data.get("data");
        var generator = generation.get("dimensions").get("minecraft:overworld").get("generator");
        String type = generator.get("type").asString("");
        String settings = generator.get("settings").asString("");
        if (!type.equals("minecraft:noise") || !(settings.equals("rtg:terrain") || settings.equals("rtg:baseline_v1/terrain"))) {
            throw new IllegalStateException("Select an RTG terrain world. Vanilla and Nursery worlds cannot use this action.");
        }

        return generation.get("seed").asNumber().result().orElseThrow(() -> new IllegalStateException("World seed missing")).longValue();
    }

    private WorldRegenerationCheck() {

    }
}
