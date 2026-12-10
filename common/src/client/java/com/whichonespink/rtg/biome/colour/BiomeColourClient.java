package com.whichonespink.rtg.biome.colour;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.config.ColourSettings;
import com.whichonespink.rtg.diagnostics.DecorationDebug;
import com.whichonespink.rtg.platform.RtgClientColourNetworking;
import com.whichonespink.rtg.platform.RtgClientHooks;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Combines the server palette with local preferences and publishes grass tint settings for rendering.
 *
 * <p>Incoming snapshots are applied on the client thread only if their connection is still current. Palette
 * updates preserve server-supplied native colours, then clear tint caches and rebuild rendering. Disconnect
 * restores native biome values and clears both saved runtime state and previews.
 *
 * <p>Config previews temporarily replace local preferences. The separate grass preview supports live
 * authoring without replacing the saved palette. Grass tint sampling is limited to the Overworld.
 */
public final class BiomeColourClient {

    private record Entry(GrassVariation settings, int rgb) {

    }

    private record State(long seed, Map<Biome, Entry> entries) {

    }

    private static volatile State preview;
    private static volatile State state = new State(0, Map.of());

    private static ColourOverrides configPreview;
    private static ColourOverrides local = ColourOverrides.empty();
    private static GrassColourRuntime.Snapshot remote;

    public static void initialize() {

        loadLocal();
        RtgClientHooks.literalCommand(List.of("rtg", "colours", "reload"), BiomeColourClient::reload);
        RtgClientColourNetworking.onDisconnect(BiomeColourClient::disconnect);
        RtgClientColourNetworking.receive(BiomeColourClient::receive);
    }

    private static void receive(GrassColourRuntime.Snapshot payload, Minecraft client) {

        client.execute(new PaletteUpdate(payload, client.getConnection()));
    }

    private record PaletteUpdate(GrassColourRuntime.Snapshot payload, ClientPacketListener connection)
        implements Runnable {

        @Override
        public void run() {

            if (connection == null || Minecraft.getInstance().getConnection() != connection) {
                return;
            }

            remote = payload;
            loadLocal();
            applyPalette();
        }
    }

    private static void disconnect(ClientPacketListener connection, Minecraft client) {

        DecorationDebug.clear();
        for (var holder : connection.registryAccess().lookupOrThrow(Registries.BIOME).listElements().toList()) {
            BiomeColours.restore(holder.value());
        }

        remote = null;
        configPreview = null;
        state = new State(0, Map.of());
        preview = null;
    }

    private static int reload(Consumer<Component> feedback) {

        int warnings = reloadLocalPalette();
        String message = "RTG local colours reloaded.";
        if (remote == null) {
            message += " They will apply when you join an RTG world.";
        }

        if (warnings > 0) {
            message += " Check the log for " + warnings + " configuration warning(s).";
        }

        feedback.accept(Component.literal(message));
        return 1;
    }

    public static int reloadLocalPalette() {

        int warnings = loadLocal();
        configPreview = null;
        applyPalette();
        return warnings;
    }

    private static int loadLocal() {

        var biomeIds = new ArrayList<String>();
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            for (var holder : connection.registryAccess().lookupOrThrow(Registries.BIOME).listElements().toList()) {
                biomeIds.add(holder.key().identifier().toString());
            }
        }

        var loaded = ColourSettings.loadClient(RtgPlatform.getConfigDir()
            .resolve("rtg/biome-colours.json5"), biomeIds);
        local = loaded.settings();
        for (String warning : loaded.warnings()) {
            Rtg.LOGGER.warn("{}", warning);
        }

        return loaded.warnings().size();
    }

    private static void applyPalette() {

        var client = Minecraft.getInstance();
        var connection = client.getConnection();
        if (remote == null || connection == null) {
            return;
        }

        var palette = new ColourPalette(remote.colours(), ColourOverrides.empty(),
            configPreview == null ? local : configPreview);
        var entries = new IdentityHashMap<Biome, Entry>();
        for (var holder : connection.registryAccess().lookupOrThrow(Registries.BIOME).listElements().toList()) {
            String id = holder.key().identifier().toString();
            if (!remote.colours().biomes().containsKey(id)) {
                continue;
            }

            BiomeColours.installNative(holder.value(), remote.nativeColours().get(id));
            BiomeColours.apply(holder.value(), id, palette);
            var variation = palette.grass(id);
            if (variation.enabled() && variation.strength() > 0) {
                entries.put(holder.value(), new Entry(variation, variation.rgb()));
            }
        }

        state = new State(remote.seed(), Collections.unmodifiableMap(entries));
        preview = null;
        if (client.level != null) {
            client.level.clearTintCaches();
            client.levelExtractor.allChanged();
        }
    }

    public static boolean canPreviewConfig() {

        return remote != null && Minecraft.getInstance().level != null;
    }

    public static ColourPalette configPalette(ColourOverrides draft) {

        var baseline = remote == null ? BiomeColourSettings.defaults() : remote.colours();
        return new ColourPalette(baseline, ColourOverrides.empty(), draft);
    }

    public static void previewConfig(ColourOverrides draft) {

        configPreview = draft;
        applyPalette();
    }

    public static void clearConfigPreview() {

        if (configPreview != null) {
            configPreview = null;
            applyPalette();
        }
    }

    public static void preview(long seed, GrassColourBook book) {

        var client = Minecraft.getInstance();
        if (client.getConnection() == null) {
            return;
        }

        var entries = new IdentityHashMap<Biome, Entry>();
        client.getConnection().registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(h -> {
            var rule = book.get(h.key().identifier().toString());
            if (rule.enabled() && rule.strength() > 0) {
                entries.put(h.value(), new Entry(rule, rule.rgb()));
            }
        });
        preview = new State(seed, Collections.unmodifiableMap(entries));
    }

    public static void clearPreview() {

        preview = null;
    }

    public static void acceptPreview() {

        if (preview != null) {
            state = preview;
        }

        preview = null;
    }

    public static int tint(Biome biome, double x, double z, int base) {

        var snapshot = preview == null ? state : preview;
        if (snapshot.entries.isEmpty()) {
            return base;
        }

        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().equals(Level.OVERWORLD)) {
            return base;
        }

        var entry = snapshot.entries.get(biome);
        return entry == null ? base : entry.settings.tint(base, entry.rgb, snapshot.seed, x, z);
    }
}
