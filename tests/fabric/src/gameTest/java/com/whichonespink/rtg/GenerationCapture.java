package com.whichonespink.rtg;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.GZIPOutputStream;

import com.google.gson.JsonObject;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * Writes semantic chunk snapshots for comparisons across builds and loaders.
 *
 * <p>Records every block and quart biome, structure starts and references, and saved block entities.
 * Registry names replace numeric IDs. Compound keys are sorted, while list order is preserved.
 * Entity simulation, lighting and tick queues aren't part of this generation snapshot.</p>
 */
public final class GenerationCapture {

    public static JsonObject write(ServerLevel level, LevelChunk chunk, Path directory) throws IOException {

        var result = new JsonObject();
        var counts = new TreeMap<String, Integer>();
        var names = new HashMap<BlockState, String>();
        var position = new BlockPos.MutableBlockPos();
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        result.addProperty("x", chunk.getPos().x());
        result.addProperty("z", chunk.getPos().z());
        result.addProperty("minY", level.getMinY());
        result.addProperty("maxY", level.getMaxY());
        try (var output = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(
            directory.resolve(chunk.getPos().x() + "_" + chunk.getPos().z() + ".txt.gz"),
            StandardOpenOption.CREATE_NEW)), StandardCharsets.UTF_8))) {
            var blocks = digest();
            for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        var state = chunk.getBlockState(position.set(baseX + x, y, baseZ + z));
                        String name = names.get(state);
                        if (name == null) {
                            name = block(state);
                            names.put(state, name);
                        }

                        line(output, blocks, "block " + x + " " + y + " " + z + " " + name);
                    }
                }
            }

            result.addProperty("blocks", hex(blocks));
            var biomes = digest();
            for (int y = level.getMinY() >> 2; y <= level.getMaxY() >> 2; y++) {
                for (int z = 0; z < 4; z++) {
                    for (int x = 0; x < 4; x++) {
                        String id = chunk.getNoiseBiome((baseX >> 2) + x, y, (baseZ >> 2) + z)
                            .unwrapKey().orElseThrow().identifier().toString();
                        counts.put(id, counts.getOrDefault(id, 0) + 1);
                        line(output, biomes, "biome " + x + " " + y + " " + z + " " + id);
                    }
                }
            }

            result.addProperty("biomes", hex(biomes));
            var structures = digest();
            var starts = new TreeMap<String, String>();
            var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
            var context = StructurePieceSerializationContext.fromLevel(level);
            for (var entry : chunk.getAllStarts().entrySet()) {
                if (entry.getValue().isValid()) {
                    starts.put(registry.getKey(entry.getKey()).toString(),
                        nbt(entry.getValue().createTag(context, chunk.getPos())));
                }
            }

            for (var entry : starts.entrySet()) {
                line(output, structures, "start " + entry.getKey() + " " + entry.getValue());
            }

            var references = new TreeMap<String, TreeSet<Long>>();
            for (var entry : chunk.getAllReferences().entrySet()) {
                var values = new TreeSet<Long>();
                for (long value : entry.getValue()) {
                    values.add(value);
                }

                references.put(registry.getKey(entry.getKey()).toString(), values);
            }

            for (var entry : references.entrySet()) {
                line(output, structures, "references " + entry.getKey() + " " + entry.getValue());
            }

            result.addProperty("structures", hex(structures));
            result.addProperty("structureStarts", starts.size());
            var entities = digest();
            var entityData = new TreeMap<String, String>();
            for (var pos : chunk.getBlockEntitiesPos()) {
                var tag = chunk.getBlockEntityNbtForSaving(pos, level.registryAccess());
                if (tag == null) {
                    throw new AssertionError("Missing saved block entity at " + pos);
                }

                entityData.put(pos.getX() + " " + pos.getY() + " " + pos.getZ(), nbt(tag));
            }

            for (var entry : entityData.entrySet()) {
                line(output, entities, "blockEntity " + entry.getKey() + " " + entry.getValue());
            }

            result.addProperty("blockEntities", hex(entities));
            result.addProperty("blockEntityCount", entityData.size());
        }

        var coverage = new JsonObject();
        for (var entry : counts.entrySet()) {
            coverage.addProperty(entry.getKey(), entry.getValue());
        }

        result.add("biomeSamples", coverage);
        return result;
    }

    private static String block(BlockState state) {

        var properties = new TreeMap<String, String>();
        for (var property : state.getProperties()) {
            properties.put(property.getName(), property(property, state));
        }

        return BuiltInRegistries.BLOCK.getKey(state.getBlock()) + properties.toString();
    }

    private static <T extends Comparable<T>> String property(Property<T> property, BlockState state) {

        return property.getName(state.getValue(property));
    }

    private static String nbt(Tag tag) {

        if (tag instanceof CompoundTag compound) {
            var values = new TreeMap<String, String>();
            for (String key : compound.keySet()) {
                values.put(key, nbt(compound.get(key)));
            }

            return values.toString();
        }

        if (tag instanceof ListTag list) {
            var values = new StringBuilder("[");
            for (int index = 0; index < list.size(); index++) {
                String value = nbt(list.get(index));
                values.append(value.length()).append(':').append(value);
            }

            return values.append(']').toString();
        }

        return tag.getId() + ":" + tag;
    }

    private static MessageDigest digest() {

        try {
            return MessageDigest.getInstance("SHA-256");
        }
        catch (NoSuchAlgorithmException exception) {
            throw new AssertionError(exception);
        }
    }

    private static String hex(MessageDigest digest) {

        return HexFormat.of().formatHex(digest.digest());
    }

    private static void line(BufferedWriter output, MessageDigest digest, String line) throws IOException {

        output.write(line);
        output.newLine();
        digest.update(line.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 10);
    }

    private GenerationCapture() {

    }
}
