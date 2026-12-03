package com.whichonespink.rtg.biome.colour;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;
import java.util.WeakHashMap;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.colour.BiomeColours.NativeColours;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.config.ColourSettings;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.platform.RtgColourNetworking;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.platform.RtgServerLifecycle;

/**
 * Prepares the server palette for vanilla biome synchronisation and optional RTG colour packets.
 *
 * <p>At server startup, authored settings and any dedicated-server preferences are resolved for the supported
 * biomes. Native biome effects travel separately so clients can still select native colours or apply local
 * preferences. Vanilla clients receive the resolved colours through their biome registry. Both prepared
 * palettes are removed when the server stops.
 *
 * <p>The registered grass feature is a data carrier and never places blocks. Integrated-server authoring
 * can refresh and resend the snapshot without changing the dedicated-server startup path.
 */
public final class GrassColourRuntime {

    public static final ResourceKey<ConfiguredFeature<?, ?>> KEY = ResourceKey.create(Registries.CONFIGURED_FEATURE,
        Rtg.id("grass_colour_variation"));

    private static final Map<MinecraftServer, Snapshot> SNAPSHOTS = new WeakHashMap<>();

    public static void register() {

        Registry.register(BuiltInRegistries.FEATURE, Rtg.id("grass_colour_variation"),
            new Feature<GrassColourBook>(GrassColourBook.CODEC) {
                public boolean place(FeaturePlaceContext<GrassColourBook> context) {

                    return false;
                }
            });
        RtgColourNetworking.registerPayload();
        RtgServerLifecycle.started(GrassColourRuntime::prepare);
        RtgServerLifecycle.stopped(GrassColourRuntime::forget);
        RtgColourNetworking.onJoin(GrassColourRuntime::sendSnapshot);
    }

    private static void prepare(MinecraftServer server) {

        var level = server.overworld();
        var generator = level.getChunkSource().getGenerator();
        if (!GenerationIdentity.rtg(generator)) {
            return;
        }

        try {
            var baseline = WorldSettingsSnapshot.applied(server).colours();

            // Exported packs carry runtime grass settings. Workbench worlds retain their saved authoring.
            if (!(generator.getBiomeSource() instanceof com.whichonespink.rtg.biome.RtgBiomeSource source
                && source.authoring() != null)
                && (!RtgPlatform.isModLoaded("rtg_workbench") || server.isDedicatedServer())) {
                var feature = server.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
                    .get(GenerationIdentity.key(generator, KEY));
                var book = GrassColourBook.empty();
                if (feature.isPresent() && feature.get().value().config() instanceof GrassColourBook configured) {
                    book = configured;
                }

                baseline = baseline.grassVariation(book);
            }

            var preferences = ColourOverrides.empty();
            if (server.isDedicatedServer()) {
                var loaded = ColourSettings.loadServer(RtgPlatform.getConfigDir()
                    .resolve("rtg/biome-colours.json5"), resolveServer(server,
                    new ColourPalette(baseline, ColourOverrides.empty(), ColourOverrides.empty())));
                preferences = loaded.settings();
                for (String warning : loaded.warnings()) {
                    Rtg.LOGGER.warn("{}", warning);
                }
            }

            var resolved = resolveServer(server, new ColourPalette(baseline, preferences, ColourOverrides.empty()));
            String json = GrassColourBook.GSON.toJson(resolved);
            if (json.length() > Snapshot.MAX_PALETTE_LENGTH) {
                throw new IOException("Resolved biome palette exceeds the network size limit");
            }

            var nativeColours = new TreeMap<String, NativeColours>();
            for (var holder : generator.getBiomeSource().possibleBiomes()) {
                var key = holder.unwrapKey();
                if (key.isPresent() && resolved.biomes().containsKey(key.get().identifier().toString())) {
                    nativeColours.put(key.get().identifier().toString(), BiomeColours.nativeColours(holder.value()));
                }
            }

            ServerBiomeColours.prepare(server.registryAccess(), resolved, nativeColours);
            SNAPSHOTS.put(server, new Snapshot(level.getSeed() ^ 0x4752415353434F4CL, resolved, nativeColours));
        }
        catch (IOException exception) {
            throw new IllegalStateException("Cannot prepare RTG biome colours", exception);
        }
    }

    private static BiomeColourSettings resolveServer(MinecraftServer server, ColourPalette palette) {

        var colours = new TreeMap<String, Map<String, String>>();
        var grass = new TreeMap<String, GrassVariation>();
        for (var holder : server.overworld().getChunkSource().getGenerator().getBiomeSource().possibleBiomes()) {
            var key = holder.unwrapKey();
            if (key.isEmpty()) {
                continue;
            }

            var id = key.get().identifier();
            if (id.getNamespace().equals("minecraft") && !BiomeRelationships.defaults().group("catalogue").contains(
                id.getPath())) {
                continue;
            }

            var fields = new TreeMap<String, String>();
            for (var field : BiomeColourSettings.Field.values()) {
                Integer rgb = palette.resolve(id.toString(), field,
                    BiomeColours.baseEffects(holder.value()).waterColor()).rgb();
                String rule = "NATIVE";
                if (rgb != null) {
                    rule = String.format(java.util.Locale.ROOT, "#%06X", rgb);
                }

                fields.put(field.key(), rule);
            }

            colours.put(id.toString(), fields);
            var variation = palette.grass(id.toString());
            if (!variation.equals(GrassVariation.defaults())) {
                grass.put(id.toString(), variation);
            }
        }

        var global = new TreeMap<>(palette.baseline().global());
        for (var entry : palette.server().global().colours().entrySet()) {
            if (entry.getValue().startsWith("#")) {
                global.put(entry.getKey(), entry.getValue());
            }
            else {
                global.remove(entry.getKey());
            }
        }

        return new BiomeColourSettings(global, colours, new GrassColourBook(grass));
    }

    public static void refreshAuthoring(MinecraftServer server) {

        if (server.isDedicatedServer()) {
            return;
        }

        prepare(server);
        var snapshot = SNAPSHOTS.get(server);
        if (snapshot != null) {
            for (var player : server.getPlayerList().getPlayers()) {
                if (RtgColourNetworking.canSend(player)) {
                    RtgColourNetworking.send(player, snapshot);
                }
            }
        }
    }

    private static void forget(MinecraftServer server) {

        ServerBiomeColours.forget(server.registryAccess());
        SNAPSHOTS.remove(server);
    }

    private static void sendSnapshot(ServerGamePacketListenerImpl handler,
                                     MinecraftServer server) {

        var snapshot = SNAPSHOTS.get(server);
        if (snapshot != null && RtgColourNetworking.canSend(handler.getPlayer())) {
            RtgColourNetworking.send(handler.getPlayer(), snapshot);
        }
    }

    public record Snapshot(long seed, BiomeColourSettings colours,
                           Map<String, NativeColours> nativeColours) implements CustomPacketPayload {

        public static final int MAX_PALETTE_LENGTH = 262144;
        private static final int MAX_BIOMES = 1024;
        private static final StreamCodec<RegistryFriendlyByteBuf, NativeColours> NATIVE_CODEC = StreamCodec.composite(
            ByteBufCodecs.fromCodecWithRegistries(BiomeSpecialEffects.CODEC), NativeColours::effects,
            ByteBufCodecs.fromCodecWithRegistries(EnvironmentAttributeMap.NETWORK_CODEC), NativeColours::attributes,
            NativeColours::new);
        public static final Type<Snapshot> TYPE = new Type<>(Rtg.id("biome_colours"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC =
            StreamCodec.of(Snapshot::encode, Snapshot::decode);

        public Snapshot {

            nativeColours = Map.copyOf(nativeColours);
            if (nativeColours.size() > MAX_BIOMES || !nativeColours.keySet().equals(colours.biomes().keySet())) {
                throw new IllegalArgumentException("Incomplete or oversized native biome palette");
            }
        }

        private static void encode(RegistryFriendlyByteBuf buffer, Snapshot snapshot) {

            buffer.writeLong(snapshot.seed);
            buffer.writeUtf(GrassColourBook.GSON.toJson(snapshot.colours), MAX_PALETTE_LENGTH);
            ByteBufCodecs.writeCount(buffer, snapshot.nativeColours.size(), MAX_BIOMES);
            for (var entry : snapshot.nativeColours.entrySet()) {
                buffer.writeUtf(entry.getKey(), 32767);
                NATIVE_CODEC.encode(buffer, entry.getValue());
            }
        }

        private static Snapshot decode(RegistryFriendlyByteBuf buffer) {

            long seed = buffer.readLong();
            var colours = GrassColourBook.GSON.fromJson(buffer.readUtf(MAX_PALETTE_LENGTH), BiomeColourSettings.class);
            int count = ByteBufCodecs.readCount(buffer, MAX_BIOMES);
            var nativeColours = new TreeMap<String, NativeColours>();
            for (int index = 0; index < count; index++) {
                String id = buffer.readUtf(32767);
                if (nativeColours.put(id, NATIVE_CODEC.decode(buffer)) != null) {
                    throw new IllegalArgumentException("Duplicate native biome palette: " + id);
                }
            }

            return new Snapshot(seed, colours, nativeColours);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {

            return TYPE;
        }
    }

    private GrassColourRuntime() {

    }
}
