package com.whichonespink.rtg.workbench.map;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import com.google.gson.Gson;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.config.RegionalSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;
import com.whichonespink.rtg.workbench.editor.WorkbenchButton;
import com.whichonespink.rtg.workbench.editor.WorkbenchText;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;
import com.whichonespink.rtg.workbench.waypoint.Waypoints;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Coordinates the scouting map, its layers, navigation, overlays and exports.
 *
 * <p>Map sampling uses applied settings through MapScoutingSession. Separate workers handle
 * sampling, saved-chunk coverage and export, with revision checks to reject stale sampling results.
 * Surface and underground layers retain their own navigation and highlight state.</p>
 *
 * <p>Viewing and exporting the map don't generate world chunks. Teleporting and saving waypoints
 * are separate player actions delegated to Waypoints.</p>
 */
public final class BiomeMapScreen extends PinkScreen implements WorkbenchPanel {

    private static ExecutorService worker(String name) {

        return Executors.newSingleThreadExecutor(r -> {
            var t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }

    private static final ExecutorService WORKER = worker("RTG scouting map"), COVERAGE_WORKER = worker(
        "RTG map coverage"), EXPORT_WORKER = worker("RTG map export");

    private record Key(String world, long seed, String settings, int x, int z, int span, int size, MapSlice slice,
                       RegionalBook variants,
                       RegionalSettings regions, double biomeSize) {

    }

    private final AtomicLong revision = new AtomicLong(), coverageRevision = new AtomicLong();
    private Future<?> work, coverageWork;
    private MapChunkCoverage.Coverage coverage;
    private BiomeMapData map, rendered;
    private Key shownKey;
    private DynamicTexture texture;
    private static final Identifier TEXTURE = Rtg.id("workbench/biome_map");
    private MapViewport viewport = new MapViewport(0, 0, 8000);
    private MapTerrain.View view = MapTerrain.View.BIOMES;

    private enum Sidebar {

        BIOMES, TERRAIN, STATS, REGIONS
    }

    private Sidebar sidebar = Sidebar.BIOMES;
    private String regionBiome = "minecraft:forest";
    private RegionalMapOverlay regionOverlay;
    private Key regionKey;
    private int regionPage;
    private RegionLegendLayout regionLayout;
    private boolean compactMap;
    private boolean filtersOpen;
    private int legendPage;
    private int legendStart;
    private int legendEnd;
    private int legendPitch;

    private int detail = 250, left = 12, top = 65, mapSize, legendX, toolX, toolY, pendingZoom;
    private int selectedX, selectedZ;
    private boolean selected, loading, started, teleporting, showLoaded, showWaypoints = true, exporting, waypointSaving, closed;
    private boolean mouseDown, dragged;
    private double dragX, dragY;
    private String status = "", coverageStatus = "", notice = "";
    private Path lastExport;
    private List<Waypoints.Waypoint> waypoints = List.of();
    private final Set<String> surfaceHighlights = new HashSet<>(), undergroundHighlights = new HashSet<>();
    private Set<String> highlights = surfaceHighlights;
    private MapSlice slice = MapSlice.SURFACE;
    private int undergroundY = -32;
    private MapTerrain.View surfaceView = MapTerrain.View.BIOMES;
    private Sidebar surfaceSidebar = Sidebar.BIOMES;
    private MapViewport surfaceViewport, undergroundViewport;

    private void switchLayer() {

        if (slice.underground()) {
            undergroundViewport = viewport;
            slice = MapSlice.SURFACE;
            highlights = surfaceHighlights;
            view = surfaceView;
            sidebar = surfaceSidebar;
            if (surfaceViewport != null) {
                viewport = surfaceViewport;
            }
        }
        else {
            surfaceViewport = viewport;
            surfaceView = view;
            surfaceSidebar = sidebar;
            slice = MapSlice.underground(undergroundY);
            highlights = undergroundHighlights;
            view = MapTerrain.View.BIOMES;
            sidebar = Sidebar.BIOMES;
            if (undergroundViewport != null) {
                viewport = undergroundViewport;
            }
        }

        map = null;
        shownKey = null;
        start();
    }

    private void changeDepth(int y) {

        var next = MapSlice.underground(y);
        if (next.equals(slice)) {
            return;
        }

        slice = next;
        undergroundY = next.y();
        map = null;
        shownKey = null;
        start();
    }

    private void lowerDepth() {

        changeDepth(slice.y() - 16);
    }

    private void lowerDepthFine() {

        changeDepth(slice.y() - 4);
    }

    private void raiseDepthFine() {

        changeDepth(slice.y() + 4);
    }

    private void raiseDepth() {

        changeDepth(slice.y() + 16);
    }

    private void playerDepth() {

        if (minecraft.player != null) {
            changeDepth(minecraft.player.blockPosition().getY());
        }
    }

    private void selectUnderground() {

        if (map == null) {
            return;
        }

        var group = new HashSet<>(MapSlice.caves());
        group.retainAll(map.counts().keySet());
        if (highlights.containsAll(group)) {
            highlights.removeAll(group);
        }
        else {
            highlights.addAll(group);
        }

        rendered = null;
        rebuildWidgets();
    }

    private final Set<MapTerrain.Family> familyHighlights = new HashSet<>();
    private Button teleport, bookmark;

    public BiomeMapScreen(Screen parent) {

        super(Component.literal("Scouting map"), parent);
    }

    private Button button(String label, int x, int y, int w, Runnable action) {

        return addRenderableWidget(
            new WorkbenchButton(Component.literal(label), b -> action.run(), x, y, w, 20));
    }

    private Button tool(String label, int w, Runnable action) {

        if (toolX + w > width - 8 && toolX > 8) {
            toolX = 8;
            toolY += 24;
        }

        var b = button(label, toolX, toolY, w, action);
        toolX += w + 4;
        return b;
    }

    private void help(Button button, String text) {

        button.setTooltip(Tooltip.create(Component.literal(text)));
    }

    @Override
    protected void init() {

        closed = false;
        toolX = 8;
        toolY = 8;
        tool("Back", 46, this::onClose);
        boolean compact = height < 340 && width < 900;
        if (compact) {
            tool(filtersOpen ? "Map controls" : "Filters", 78, this::toggleFilters);
        }

        if (!compact || !filtersOpen) {
            mapControls();
        }

        if (!compact) {
            toolX = 8;
            toolY += 24;
        }

        if (!compact || filtersOpen) {
            mapFilters();
        }

        top = toolY + 28;
        regionLayout = RegionLegendLayout.fit(top, mapFooter());
        compactMap = height - top < 250;
        int reserved = 125;
        if (compactMap) {
            reserved = view == MapTerrain.View.ELEVATION ? 94 : 70;
        }

        mapSize = Math.max(32, Math.min((int) (width * .49), height - top - reserved));
        legendX = left + mapSize + 12;
        int tabWidth = Math.max(25, (width - legendX - 12) / (slice.underground() ? 2 : 4));
        int tabIndex = 0;
        for (var tab : Sidebar.values()) {
            if (slice.underground() && (tab == Sidebar.TERRAIN || tab == Sidebar.REGIONS)) {
                continue;
            }

            button(switch (tab) {
                case BIOMES -> "Biomes";
                case TERRAIN -> "Terrain";
                case STATS -> "Statistics";
                case REGIONS -> "Variants";
            }, legendX + tabIndex++ * tabWidth, top, tabWidth - 3, () -> {
                if (tab == Sidebar.REGIONS && highlights.size() == 1) {
                    regionBiome = highlights.iterator().next();
                    regionKey = null;
                }

                sidebar = tab;
                legendPage = 0;
                rendered = null;
                rebuildWidgets();
            });
        }

        if (sidebar == Sidebar.BIOMES) {
            biomeLegend();
        }
        else if (sidebar == Sidebar.TERRAIN) {
            terrainLegend();
        }

        if (sidebar == Sidebar.REGIONS) {
            button("< Biome", legendX, top + 25, 65, this::previousRegionBiome);
            button("Biome >", legendX + 68, top + 25, 65, this::nextRegionBiome);
            var next = button("Next variants", legendX + 136, top + 25, 88, this::nextRegionPage);
            help(next, "Show the next page of variants. Blended colours show where variants meet. "
                + "The map predicts the applied settings and dims other biomes.");
        }

        teleport = button("Teleport to Y" + slice.teleportY(), width - 145, height - 27, 137, this::teleport);
        teleport.active = selected && !teleporting && !loading;
        help(teleport,
            slice.underground() ? "Switch to spectator mode and teleport at the displayed depth. The destination may be solid rock." : "Switch to creative mode and teleport to Y300 with flight enabled.");
        bookmark = button(waypointSaving ? "Saving..." : "Add waypoint", width - 255, height - 27, 106,
            this::saveWaypoint);
        bookmark.active = selected && !waypointSaving;
        help(bookmark,
            "Save the selected map location at Y" + slice.teleportY() + ". Rename it in the waypoint manager.");
        if (!started) {
            started = true;
            if (minecraft.player != null) {
                viewport = new MapViewport(minecraft.player.blockPosition().getX(),
                    minecraft.player.blockPosition().getZ(), 8000);
            }

            refreshWaypoints();
            start();
        }
    }

    private void toggleFilters() {

        filtersOpen = !filtersOpen;
        rebuildWidgets();
    }

    private void mapControls() {

        tool(slice.underground() ? "Layer: Underground" : "Layer: Surface", 124, this::switchLayer);
        if (!slice.underground()) {
            tool("View: " + view.label, 132, () -> {
                view = MapTerrain.View.values()[(view.ordinal() + 1) % MapTerrain.View.values().length];
                sidebar = view == MapTerrain.View.TERRAIN ? Sidebar.TERRAIN : Sidebar.BIOMES;
                rendered = null;
                rebuildWidgets();
            });
        }

        help(tool("-", 22, () -> zoom(false, .5, .5)), "Zoom out; scroll over the map to zoom around the pointer.");
        help(tool("+", 22, () -> zoom(true, .5, .5)), "Zoom in. Range: 1,000 to 16,000 blocks.");
        tool("Player", 50, () -> {
            if (minecraft.player != null) {
                viewport = new MapViewport(minecraft.player.blockPosition().getX(),
                    minecraft.player.blockPosition().getZ(), viewport.span());
                start();
            }
        });
        for (String direction : new String[]{"N", "W", "E", "S"}) {
            tool(direction, 22, () -> {
                int x = 0;
                if (direction.equals("W")) {
                    x = -1;
                }
                else if (direction.equals("E")) {
                    x = 1;
                }

                int z = 0;
                if (direction.equals("N")) {
                    z = -1;
                }
                else if (direction.equals("S")) {
                    z = 1;
                }

                pan(x, z);
            });
        }

        tool(viewport.span() + " blocks", 82, () -> {
            int x = viewport.x();
            int z = viewport.z();
            int span;
            if (viewport.span() == 4000) {
                span = 8000;
            }
            else if (viewport.span() == 8000) {
                span = 16000;
            }
            else {
                span = 4000;
            }

            viewport = new MapViewport(x, z, span);
            start();
        });
        tool(detail == 250 ? "Detail: quick" : "Detail: fine", 88, () -> {
            detail = detail == 250 ? 500 : 250;
            start();
        });
        tool(loading ? "Cancel" : "Generate", 72, () -> {
            if (loading) {
                cancel();
                status = "Cancelled; previous visible map remains usable.";
                rebuildWidgets();
            }
            else {
                start();
            }
        });
        var export = tool(exporting ? "Exporting..." : "Export", 68, this::export);
        export.active = sidebar != Sidebar.REGIONS && map != null && !exporting && !loading && !map.counts().containsKey(
            "rtg:unmapped");
        help(export,
            "Switch away from Variants to export. Save the unfiltered current view as PNG, plus sample CSV and applied-settings JSON. Does not generate chunks.");
    }

    private void mapFilters() {

        if (slice.underground()) {
            tool("All Underground", 108, this::selectUnderground).active = map != null;
            tool("Y -16", 46, this::lowerDepth).active = slice.y() > MapSlice.MIN_Y;
            tool("Y -4", 42, this::lowerDepthFine).active = slice.y() > MapSlice.MIN_Y;
            var depth = tool("Y: " + slice.y(), 58, this::playerDepth);
            help(depth,
                "Horizontal biome slice. Click to use player height, snapped to the 4-block biome grid. Range: -64 to 60.");
            tool("Y +4", 42, this::raiseDepthFine).active = slice.y() < MapSlice.MAX_Y;
            tool("Y +16", 46, this::raiseDepth).active = slice.y() < MapSlice.MAX_Y;
        }
        else {
            for (var climate : BiomeTemperatureBand.values()) {
                var b = tool("All " + climate.label, climate == BiomeTemperatureBand.TEMPERATE ? 90 : 74,
                    () -> selectClimate(climate));
                b.active = map != null;
                help(b, climate.help + " Uses biome base temperature; toggles present biomes in this group.");
            }

            var oceans = tool("All Oceans", 78, () -> selectClimate(null));
            oceans.active = map != null;
        }

        tool("Clear selection", 92, () -> {
            highlights.clear();
            if (!slice.underground()) {
                familyHighlights.clear();
            }

            rendered = null;
            rebuildWidgets();
        });
        var loaded = tool(showLoaded ? "Loaded Chunks: ON" : "Loaded Chunks", 108, () -> {
            showLoaded = !showLoaded;
            rendered = null;
            if (showLoaded) {
                refreshCoverage();
            }
            else {
                cancelCoverage();
            }

            rebuildWidgets();
        });
        help(loaded,
            "Dim areas without saved or currently loaded FULL chunks. Toggle off/on to refresh. No chunks are generated.");
        tool(showWaypoints ? "Waypoints: ON" : "Waypoints: OFF", 96, () -> {
            showWaypoints = !showWaypoints;
            if (showWaypoints) {
                refreshWaypoints();
            }

            rebuildWidgets();
        });
    }

    private void nextLegendPage() {

        legendPage++;
        rebuildWidgets();
    }

    private int layoutLegend(int entries, int columns, int bottomMargin) {

        int available = Math.max(14, height - top - bottomMargin);
        int rows = Math.max(1, Math.ceilDiv(entries, columns));
        if (rows * 14 > available) {
            available -= 23;
            rows = Math.max(1, available / 14);
            int pages = Math.ceilDiv(entries, rows * columns);
            legendPage %= pages;
            button("Next page (" + (legendPage + 1) + "/" + pages + ")", legendX,
                top + 25 + available + 3, width - legendX - 15, this::nextLegendPage);
        }
        else {
            legendPage = 0;
        }

        legendStart = legendPage * rows * columns;
        legendEnd = Math.min(entries, legendStart + rows * columns);
        legendPitch = Math.clamp(available / rows, 14, 22);
        return rows;
    }

    private void selectClimate(BiomeTemperatureBand climate) {

        if (map == null || minecraft.getSingleplayerServer() == null) {
            return;
        }

        var registry = minecraft.getSingleplayerServer().registryAccess().lookupOrThrow(Registries.BIOME);
        var group = new HashSet<String>();
        for (String id : map.counts().keySet()) {
            var biome = registry.getOrThrow(
                ResourceKey.create(Registries.BIOME, Identifier.parse(id)));
            boolean matches;
            if (climate == null) {
                matches = biome.is(BiomeTags.IS_OCEAN);
            }
            else {
                matches = BiomeTemperatureBand.of(biome.value().getBaseTemperature()) == climate;
            }

            if (matches) {
                group.add(id);
            }
        }

        if (highlights.containsAll(group)) {
            highlights.removeAll(group);
        }
        else {
            highlights.addAll(group);
        }

        rendered = null;
        rebuildWidgets();
    }

    private void biomeLegend() {

        var present = map == null ? Set.<String>of() : map.counts().keySet();
        var catalogue = new TreeSet<>(BiomeRelationships.defaults().group("catalogue"));
        if (slice.underground()) {
            catalogue.clear();
            catalogue.addAll(MapSlice.caves());
        }
        else {
            catalogue.addAll(present);
        }

        var names = new ArrayList<>(catalogue);
        int columns = Math.clamp((width - legendX - 12) / 110, 1, 3);
        int rows = layoutLegend(names.size(), columns, 94);
        int columnWidth = (width - legendX - 12) / columns;
        for (int i = legendStart; i < legendEnd; i++) {
            int slot = i - legendStart;
            String id = names.get(i);
            boolean active = present.contains(id);
            var b = new LegendButton(id, legendX + (slot / rows) * columnWidth, top + 25 + (slot % rows) * legendPitch,
                columnWidth - 3, legendPitch - 1);
            b.active = active;
            String description = BiomeMapData.name(id);
            if (active) {
                description += String.format(Locale.ROOT, " | %.2f%% of samples", map.percent(map.counts().get(id)));
            }
            else {
                description += " - absent from this map slice";
            }

            help(b, description);
            addRenderableWidget(b);
        }
    }

    private void terrainLegend() {

        var families = MapTerrain.Family.values();
        layoutLegend(families.length, 1, 109);
        var present = new HashSet<MapTerrain.Family>();
        if (map != null) {
            for (int z = 0; z < map.size(); z++) {
                for (int x = 0; x < map.size(); x++) {
                    present.add(map.family(x, z));
                }
            }
        }

        for (int i = legendStart; i < legendEnd; i++) {
            var family = families[i];
            var b = button((familyHighlights.contains(family) ? "> " : "") + family.label, legendX + 12,
                top + 25 + (i - legendStart) * legendPitch, width - legendX - 24, () -> {
                    if (!familyHighlights.add(family)) {
                        familyHighlights.remove(family);
                    }

                    rendered = null;
                    rebuildWidgets();
                });
            b.setHeight(legendPitch - 2);
            b.active = present.contains(family);
            help(b, "Dominant approximate terrain blend. Filtering works in every map view.");
        }
    }

    private final class LegendButton extends Button {

        private final String biome;

        LegendButton(String id, int x, int y, int w, int h) {

            super(x, y, w, Math.max(1, h),
                Component.literal((highlights.contains(id) ? "> " : "") + BiomeMapData.name(id)), b -> {
                    if (!highlights.add(id)) {
                        highlights.remove(id);
                    }

                    rendered = null;
                    rebuildWidgets();
                }, DEFAULT_NARRATION);
            biome = id;
        }

        @Override
        public void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {

            boolean chosen = highlights.contains(biome);
            int background;
            if (!active) {
                background = 0xFF222824;
            }
            else if (chosen) {
                background = 0xFF405938;
            }
            else if (isHoveredOrFocused()) {
                background = 0xFF38413E;
            }
            else {
                background = 0xFF2A3130;
            }

            g.fill(getX(), getY(), getRight(), getBottom(), background);
            if (chosen || isFocused()) {
                g.outline(getX(), getY(), getWidth(), getHeight(), chosen ? 0xFFB5D988 : 0xFF899C92);
            }

            int swatch = Math.max(1, Math.min(8, getHeight() - 2));
            g.fill(getX() + 2, getY() + (getHeight() - swatch) / 2, getX() + 2 + swatch,
                getY() + (getHeight() + swatch) / 2, active ? slice.biomeColour(biome) : 0xFF555B55);
            var text = WorkbenchText.label(getMessage().getString());
            float scale = Math.max(.1f, Math.min(1,
                Math.min((getHeight() - 1) / 9f, (getWidth() - swatch - 8) / (float) Math.max(1, font.width(text)))));
            g.pose().pushMatrix();
            g.pose().translate(getX() + swatch + 5, getY() + (getHeight() - 8 * scale) / 2f);
            g.pose().scale(scale, scale);
            g.text(font, text, 0, 0, active ? 0xFFF1F4EF : 0xFF777D77, false);
            g.pose().popMatrix();
        }
    }

    public boolean ready() {

        return map != null && !loading && pendingZoom == 0;
    }

    public String mapStatus() {

        return status;
    }

    public BiomeMapData data() {

        return map;
    }

    public int mapLeft() {

        return left;
    }

    public int mapTop() {

        return top;
    }

    public int mapPixels() {

        return mapSize;
    }

    public MapTerrain.View mapView() {

        return view;
    }

    public Path lastExport() {

        return lastExport;
    }

    public boolean isExporting() {

        return exporting;
    }

    private void cancel() {

        revision.incrementAndGet();
        if (work != null) {
            work.cancel(true);
        }

        work = null;
        loading = false;
        pendingZoom = 0;
    }

    private void pan(int x, int z) {

        viewport = viewport.pan(x * viewport.span() / 2, z * viewport.span() / 2);
        start();
    }

    private void zoom(boolean in, double fx, double fz) {

        viewport = viewport.zoom(in, fx, fz);
        start();
    }

    private void start() {

        cancel();
        cancelCoverage();
        coverage = null;
        selected = false;
        rendered = null;
        mouseDown = false;
        dragged = false;
        dragX = dragY = 0;
        notice = "";
        var server = minecraft.getSingleplayerServer();
        if (server == null || !WorkbenchWorldAccess.supported(
            server) || server.isPublished() || WorldRegeneration.busy()) {
            status = "Open an idle local RTG world first.";
            return;
        }

        try {
            var root = server.getWorldPath(LevelResource.ROOT);
            var tuning = WorldSettingsSnapshot.applied(server);

            long seed = server.overworld().getSeed();
            var registries = server.registryAccess();
            var activeSource = (RtgBiomeSource) server.overworld().getChunkSource().getGenerator().getBiomeSource();
            double biomeSize = activeSource.creation() == null ? 1 : activeSource.creation().biomeRegionSize();
            var key = new Key(root.toAbsolutePath().normalize().toString(), seed,
                new Gson().toJson(tuning), viewport.x(), viewport.z(), viewport.span(), detail, slice,
                tuning.regions(), activeSource.generationPolicies().regionalBiomes(), biomeSize);
            long token = revision.get(), generation = MapScoutingSession.generation();
            loading = true;
            status = "Sampling requested area; previous map stays visible...";
            var client = minecraft;
            work = WORKER.submit(() -> {
                try {
                    if (revision.get() != token) {
                        throw new CancellationException();
                    }

                    var source = server.overworld().getChunkSource().getGenerator().getBiomeSource();
                    var definitions = ((RtgBiomeSource) source).placementDefinitions();
                    var session = MapScoutingSession.get(server, root,
                        definitions.fingerprint() + ":" + seed + ":" + key.settings + key.slice.cacheSuffix(),
                        generation,
                        () -> new TerrainSampler(registries, source, seed, tuning));
                    var cache = session.cache;
                    long cachedBefore = cache.hits;
                    var available = BiomeMapData.sampleTerrain(key.x, key.z, key.span, key.size, (x, z) -> {
                        try {
                            var value = cache.sample(MapTileCache.spacing(key.span, key.size), x, z, (xx, zz) -> null);
                            if (value == null) {
                                return new BiomeMapData.Sample("rtg:unmapped", 63, MapTerrain.Family.UPLANDS);
                            }

                            return value;
                        }
                        catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }, () -> revision.get() != token || MapScoutingSession.generation() != generation, pct -> {
                    });
                    boolean hasCached = cache.hits > cachedBefore;
                    if (hasCached) {
                        client.execute(() -> {
                            if (revision.get() != token || MapScoutingSession.generation() != generation) {
                                return;
                            }

                            map = available;
                            shownKey = key;
                            rendered = null;
                            status = "Cached areas loaded; filling missing areas...";
                            rebuildWidgets();
                        });
                    }

                    for (int count : hasCached ? new int[]{key.size} : new int[]{64, key.size}) {
                        var grid = BiomeMapData.sampleTerrain(key.x, key.z, key.span, count, (x, z) -> {
                            try {
                                return cache.sample(MapTileCache.spacing(key.span, count), x, z,
                                    (xx, zz) -> MapTerrain.sample(session.sampler(), tuning, xx, zz, key.slice));
                            }
                            catch (IOException e) {
                                throw new UncheckedIOException(e);
                            }
                        }, () -> revision.get() != token || MapScoutingSession.generation() != generation, pct -> {
                            if (pct % 10 == 0) {
                                client.execute(() -> {
                                    if (revision.get() == token) {
                                        status = (count == 64 ? "Preview" : "Refining") + " " + pct + "% | requested " + key.x + ", " + key.z + " / " + key.span + " blocks";
                                    }
                                });
                            }
                        });
                        cache.flush();
                        client.execute(() -> {
                            if (revision.get() != token || MapScoutingSession.generation() != generation) {
                                return;
                            }

                            map = grid;
                            shownKey = key;
                            rendered = null;
                            selected = false;
                            if (count == key.size) {
                                loading = false;
                                status = count + " x " + count + " samples | " + String.format(Locale.ROOT, "%.1f",
                                    key.span / (double) count) + " blocks/sample | " + (key.slice.underground() ? "underground Y " + key.slice.y() : "saved climate " + tuning.world().climateBreadth() + "x");
                                if (showLoaded) {
                                    refreshCoverage();
                                }
                            }

                            rebuildWidgets();
                        });
                    }
                }
                catch (CancellationException ignored) {
                }
                catch (Exception e) {
                    Rtg.LOGGER.warn("Scouting map failed", e);
                    client.execute(() -> {
                        if (revision.get() == token) {
                            loading = false;
                            status = "Map failed: " + e.getMessage();
                            rebuildWidgets();
                        }
                    });
                }
            });
            rebuildWidgets();
        }
        catch (Exception e) {
            loading = false;
            status = "Cannot read applied settings: " + e.getMessage();
            rebuildWidgets();
        }
    }

    private void refreshWaypoints() {

        var client = minecraft;
        Waypoints.read(client).whenComplete((state, error) -> client.execute(() -> {
            if (closed) {
                return;
            }

            if (error == null) {
                waypoints = state.book().waypoints();
            }
            else {
                notice = "Waypoints unavailable: " + error.getMessage();
            }
        }));
    }

    private void saveWaypoint() {

        if (!selected || waypointSaving || minecraft.player == null) {
            return;
        }

        for (var w : waypoints) {
            if (w.dimension().equals("minecraft:overworld") && (int) Math.floor(w.x()) == selectedX && (int) Math.floor(
                w.z()) == selectedZ && (int) Math.floor(w.y()) == slice.teleportY()) {
                notice = "Waypoint already saved: " + w.name();
                return;
            }
        }

        String label = "Map " + selectedX + ", " + selectedZ;
        int ix = cellX(selectedX), iz = cellZ(selectedZ);
        if (map != null && ix >= 0 && iz >= 0 && ix < map.size() && iz < map.size()) {
            label = BiomeMapData.name(map.biome(ix, iz)) + " " + selectedX + ", " + selectedZ;
        }

        if (slice.underground()) {
            label = "Y" + slice.y() + " " + label;
        }

        var point = new Waypoints.Waypoint(UUID.randomUUID().toString(),
            label.length() > 64 ? label.substring(0, 64) : label, "minecraft:overworld", selectedX + .5,
            slice.teleportY(), selectedZ + .5, Mth.wrapDegrees(minecraft.player.getYRot()),
            minecraft.player.getXRot());
        waypointSaving = true;
        rebuildWidgets();
        var client = minecraft;
        Waypoints.save(client, point).whenComplete((state, error) -> client.execute(() -> {
            waypointSaving = false;
            if (error != null) {
                notice = "Waypoint failed: " + error.getMessage();
            }
            else {
                waypoints = state.book().waypoints();
                notice = "Waypoint saved; rename it in the waypoint manager.";
            }

            if (!closed) {
                rebuildWidgets();
            }
        }));
    }

    private void export() {

        if (map == null || shownKey == null || exporting || loading || map.counts().containsKey("rtg:unmapped")) {
            return;
        }

        var snapshot = map;
        var key = shownKey;
        var mode = view;
        var client = minecraft;
        exporting = true;
        rebuildWidgets();
        notice = "Exporting visible map...";
        var folder = RtgPlatform.getGameDir().resolve("rtg-map-exports");
        EXPORT_WORKER.submit(() -> {
            try {
                var result = MapExport.write(folder, snapshot, mode, key.seed, key.settings, key.slice);
                client.execute(() -> {
                    lastExport = result;
                    exporting = false;
                    notice = "Saved PNG, CSV and JSON in rtg-map-exports/" + result.getFileName();
                    if (!closed) {
                        rebuildWidgets();
                    }
                });
            }
            catch (Exception e) {
                Rtg.LOGGER.warn("Map export failed", e);
                client.execute(() -> {
                    exporting = false;
                    notice = "Export failed: " + e.getMessage();
                    if (!closed) {
                        rebuildWidgets();
                    }
                });
            }
        });
    }

    private void cancelCoverage() {

        coverageRevision.incrementAndGet();
        if (coverageWork != null) {
            coverageWork.cancel(true);
        }

        coverageWork = null;
    }

    private void refreshCoverage() {

        cancelCoverage();
        coverage = null;
        rendered = null;
        if (map == null) {
            coverageStatus = "Generate the biome map first.";
            return;
        }

        var server = minecraft.getSingleplayerServer();
        if (server == null || server.isPublished() || WorldRegeneration.busy()) {
            return;
        }

        var grid = map;
        long token = coverageRevision.get();
        coverageStatus = "Reading generated chunk coverage...";
        var scanner = server.overworld().getChunkSource().chunkScanner();
        var folder = server.getWorldPath(LevelResource.ROOT).resolve("dimensions/minecraft/overworld/region");
        var live = MapChunkCoverage.liveSnapshot();
        coverageWork = COVERAGE_WORKER.submit(() -> {
            try {
                var result = MapChunkCoverage.scan(folder, scanner, live, grid.centreX(), grid.centreZ(), grid.span(),
                    () -> coverageRevision.get() != token);
                minecraft.execute(() -> {
                    if (coverageRevision.get() != token) {
                        return;
                    }

                    coverage = result;
                    rendered = null;
                    coverageStatus = "Loaded Chunks: " + result.full().cardinality() + " fully generated | snapshot; toggle off/on to refresh";
                });
            }
            catch (CancellationException | InterruptedException ignored) {
            }
            catch (Exception e) {
                minecraft.execute(() -> {
                    if (coverageRevision.get() == token) {
                        coverageStatus = "Coverage unavailable: " + e.getMessage();
                    }
                });
            }
        });
    }

    public boolean coverageReady() {

        return coverage != null;
    }

    private void teleport() {

        var server = minecraft.getSingleplayerServer();
        if (!selected || loading || pendingZoom != 0 || teleporting || server == null || server.isPublished() || !WorkbenchWorldAccess.supported(
            server) || WorldRegeneration.busy() || minecraft.player == null) {
            return;
        }

        var uuid = minecraft.player.getUUID();
        int x = selectedX, z = selectedZ;
        int y = slice.teleportY();
        GameType gameMode;
        if (slice.underground()) {
            gameMode = GameType.SPECTATOR;
        }
        else {
            gameMode = GameType.CREATIVE;
        }

        teleporting = true;
        teleport.active = false;
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayer(uuid);
                var level = server.overworld();
                if (player == null || !level.getWorldBorder().isWithinBounds(
                    new BlockPos(x, y, z))) {
                    throw new IllegalStateException("Destination unavailable or outside world border");
                }

                var previousMode = player.gameMode.getGameModeForPlayer();
                player.setGameMode(gameMode);
                try {
                    if (!player.teleportTo(level, x + .5, y, z + .5, Set.of(), player.getYRot(), player.getXRot(),
                        false)) {
                        throw new IllegalStateException("Teleport failed");
                    }
                }
                catch (Exception e) {
                    player.setGameMode(previousMode);
                    throw e;
                }

                player.setDeltaMovement(Vec3.ZERO);
                player.fallDistance = 0;
                if (player.getAbilities().mayfly) {
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                }

                minecraft.execute(() -> {
                    teleporting = false;
                    if (minecraft.gui.screen() == this) {
                        minecraft.gui.setScreen(null);
                    }
                });
            }
            catch (Exception e) {
                minecraft.execute(() -> {
                    teleporting = false;
                    status = e.getMessage();
                    if (minecraft.gui.screen() == this) {
                        rebuildWidgets();
                    }
                });
            }
        });
    }

    private boolean inside(double x, double y) {

        return map != null && x >= left && x < left + mapSize && y >= top && y < top + mapSize;
    }

    private int cellX(int worldX) {

        if (map == null) {
            return -1;
        }

        return (int) Math.floor((worldX - (map.centreX() - map.span() / 2.0)) * map.size() / map.span());
    }

    private int cellZ(int worldZ) {

        if (map == null) {
            return -1;
        }

        return (int) Math.floor((worldZ - (map.centreZ() - map.span() / 2.0)) * map.size() / map.span());
    }

    private Waypoints.Waypoint waypointAt(double mx, double my) {

        if (!showWaypoints || map == null) {
            return null;
        }

        for (var w : waypoints) {
            if (w.dimension().equals("minecraft:overworld")) {
                double px = left + (w.x() - (map.centreX() - map.span() / 2.0)) * mapSize / map.span(), py = top + (w.z() - (map.centreZ() - map.span() / 2.0)) * mapSize / map.span();
                if (Math.abs(px - mx) <= 4 && Math.abs(py - my) <= 4) {
                    return w;
                }
            }
        }

        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {

        if (e.button() == 0 && !loading && pendingZoom == 0 && inside(e.x(), e.y())) {
            mouseDown = true;
            dragged = false;
            dragX = dragY = 0;
            int x = (int) ((e.x() - left) * map.size() / mapSize), z = (int) ((e.y() - top) * map.size() / mapSize);
            var waypoint = waypointAt(e.x(), e.y());
            selectedX = waypoint == null ? map.x(x) : (int) Math.floor(waypoint.x());
            selectedZ = waypoint == null ? map.z(z) : (int) Math.floor(waypoint.z());
            selected = true;
            teleport.active = !teleporting;
            bookmark.active = !waypointSaving;
            return true;
        }

        return super.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {

        if (mouseDown) {
            dragX += dx;
            dragY += dy;
            dragged |= Math.hypot(dragX, dragY) > 4;
            return true;
        }

        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {

        if (mouseDown) {
            mouseDown = false;
            if (dragged && map != null) {
                viewport = new MapViewport(map.centreX() - (int) Math.round(dragX * map.span() / mapSize),
                    map.centreZ() - (int) Math.round(dragY * map.span() / mapSize), map.span());
                start();
            }

            dragged = false;
            dragX = dragY = 0;
            return true;
        }

        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {

        if (inside(x, y) && vertical != 0) {
            if (pendingZoom == 0) {
                viewport = new MapViewport(map.centreX(), map.centreZ(), map.span());
            }

            viewport = viewport.zoom(vertical > 0, (x - left) / mapSize, (y - top) / mapSize);
            pendingZoom = 6;
            status = "Zoom: " + viewport.span() + " blocks; preparing...";
            return true;
        }

        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public void tick() {

        super.tick();
        if (pendingZoom > 0 && --pendingZoom == 0) {
            start();
        }
    }

    private void previousRegionBiome() {

        changeRegionBiome(-1);
    }

    private void nextRegionBiome() {

        changeRegionBiome(1);
    }

    private void changeRegionBiome(int direction) {

        if (map == null) {
            return;
        }

        var biomes = new ArrayList<>(new TreeSet<>(map.counts().keySet()));
        if (!biomes.isEmpty()) {
            int index = -1;
            for (int i = 0; i < biomes.size(); i++) {
                if (BiomeIds.canonical(biomes.get(i)).equals(BiomeIds.canonical(regionBiome))) {
                    index = i;
                    break;
                }
            }

            regionBiome = biomes.get(Math.floorMod(index + direction, biomes.size()));
            regionPage = 0;
            regionKey = null;
            rendered = null;
            rebuildWidgets();
        }
    }

    private void nextRegionPage() {

        if (regionOverlay != null) {
            regionPage = (regionPage + 1) % regionLayout.pages(regionOverlay.variants().size());
        }
    }

    private int mapFooter() {

        return height - 65;
    }

    private void prepareRegionOverlay() {

        if (shownKey == null || (regionKey == shownKey && regionOverlay != null)) {
            return;
        }

        regionOverlay = new RegionalMapOverlay(shownKey.seed, regionBiome,
            shownKey.variants.variants(BiomeIds.canonical(regionBiome)),
            shownKey.regions, shownKey.biomeSize);
        regionKey = shownKey;
        regionPage = 0;
    }

    private void regionLegend(GuiGraphicsExtractor g, int mx, int my) {

        if (map == null || regionOverlay == null) {
            return;
        }

        int w = width - legendX - 12;
        int count = regionOverlay.variants().size();
        int pages = regionLayout.pages(count);
        regionPage = Math.min(regionPage, pages - 1);
        String name = BiomeMapData.name(regionBiome);
        if (regionLayout.heading()) {
            String title = name;
            if (pages > 1) {
                title += "  (" + (regionPage + 1) + "/" + pages + ")";
            }

            line(g, title, legendX, top + 50, w, 0xFFFFFFFF);
        }

        if (!regionLayout.compact()) {
            line(g, "Applied regions / blended colours show mixtures", legendX, top + 65, w, 0xFFCBD5C6);
            line(g, "Prediction only. Other biomes are muted.", legendX, top + 78, w, 0xFFCBD5C6);
        }

        int first = regionPage * regionLayout.rows();
        for (int i = first; i < Math.min(first + regionLayout.rows(), count); i++) {
            var variant = regionOverlay.variants().get(i);
            int y = regionLayout.firstY() + (i - first) * regionLayout.pitch();
            String label = (i + 1) + ". " + variant.name() + " (weight " + variant.weight() + ")";
            g.fill(legendX, y, legendX + 8, y + 8, regionOverlay.colour(variant.id()));
            line(g, label, legendX + 12, y, w - 12, 0xFFFFFFFF);
            if (!regionLayout.compact()) {
                line(g, variant.id(), legendX + 12, y + 10, w - 12, 0xFFCBD5C6);
            }

            if (mx >= legendX && mx < legendX + w && my >= y && my < y + regionLayout.pitch()) {
                var details = WorkbenchText.label(name + "\n" + label + "\n" + variant.id());
                g.setTooltipForNextFrame(font, font.split(details, Math.min(300, width - 24)), mx, my);
            }
        }
    }

    private void texture() {

        if (map == rendered && texture != null) {
            return;
        }

        if (sidebar == Sidebar.REGIONS) {
            prepareRegionOverlay();
        }

        var image = new NativeImage(map.size(), map.size(), false);
        for (int z = 0; z < map.size(); z++) {
            for (int x = 0; x < map.size(); x++) {
                int c = shownKey.slice.colour(map, x, z, view);
                if (sidebar == Sidebar.REGIONS && regionOverlay != null) {
                    if (regionOverlay.matches(map.biome(x, z))) {
                        c = regionOverlay.colour(map.x(x), map.z(z));
                    }
                    else {
                        c = 0xFF292D2A;
                    }
                }
                else if ((!highlights.isEmpty() && !highlights.contains(map.biome(x,
                    z))) || (!slice.underground() && !familyHighlights.isEmpty() && !familyHighlights.contains(
                    map.family(x, z)))) {
                    c = MapTerrain.shade(c, .12);
                }

                if (showLoaded && coverage != null) {
                    int x0 = map.centreX() - map.span() / 2 + x * map.span() / map.size(), z0 = map.centreZ() - map.span() / 2 + z * map.span() / map.size();
                    int x1 = map.centreX() - map.span() / 2 + (x + 1) * map.span() / map.size() - 1, z1 = map.centreZ() - map.span() / 2 + (z + 1) * map.span() / map.size() - 1;
                    if (!coverage.any(x0, z0, x1, z1)) {
                        c = MapTerrain.shade(c, .12);
                    }
                }

                image.setPixel(x, z, c);
            }
        }

        if (texture != null) {
            minecraft.getTextureManager().release(TEXTURE);
        }

        texture = new DynamicTexture(() -> "RTG scouting map", image);
        minecraft.getTextureManager().register(TEXTURE, texture);
        rendered = map;
    }

    private void marker(GuiGraphicsExtractor g, int x, int z, int colour, int radius) {

        double fx = (x - (map.centreX() - map.span() / 2.0)) / map.span(), fz = (z - (map.centreZ() - map.span() / 2.0)) / map.span();
        if (fx < 0 || fz < 0 || fx >= 1 || fz >= 1) {
            return;
        }

        int px = left + (int) (fx * mapSize) + (dragged ? (int) dragX : 0);
        int py = top + (int) (fz * mapSize) + (dragged ? (int) dragY : 0);
        g.fill(px - radius, py - 1, px + radius + 1, py + 2, colour);
        g.fill(px - 1, py - radius, px + 2, py + radius + 1, colour);
    }

    private void line(GuiGraphicsExtractor g, String text, int x, int y, int available, int colour) {

        g.text(font, WorkbenchText.fit(font, text, Math.max(1, available)), x, y, colour, false);
    }

    private void statistics(GuiGraphicsExtractor g) {

        if (map == null) {
            return;
        }

        var lines = new ArrayList<String>();
        if (slice.underground()) {
            lines.add("Underground biome slice at Y" + slice.y());
            int caveCount = 0;
            for (var entry : map.counts().entrySet()) {
                if (MapSlice.caves().contains(entry.getKey())) {
                    caveCount += entry.getValue();
                }
            }

            lines.add(String.format(Locale.ROOT, "Cave biomes: %.1f%%", map.percent(caveCount)));
            lines.add("Includes solid rock as well as open caves.");
            lines.add("Muted colours: ordinary biome assignments.");
            for (String id : new TreeSet<>(MapSlice.caves())) {
                lines.add(String.format(Locale.ROOT, "%5.1f%%  %s", map.percent(map.counts().getOrDefault(id, 0)),
                    BiomeMapData.name(id)));
            }
        }
        else {
            lines.add("Sampled overview (whole visible map)");
            lines.add(String.format(Locale.ROOT, "Dry ground (est.): %.1f%%", 100 - map.percent(map.submerged())));
            lines.add(String.format(Locale.ROOT, "Below sea level (est.): %.1f%%", map.percent(map.submerged())));
            lines.add(String.format(Locale.ROOT, "Ocean biomes: %.1f%%", map.percent(map.marine())));
            lines.add(String.format(Locale.ROOT, "River biomes: %.1f%%",
                map.percent(map.counts().getOrDefault("river", 0) + map.counts().getOrDefault("frozen_river", 0))));
            lines.add(String.format(Locale.ROOT, "Ground Y: %.0f to %.0f (mean %.0f)", map.minHeight(), map.maxHeight(),
                map.meanHeight()));
            lines.add("Biomes present: " + map.counts().size());
            lines.add("Below sea level includes ocean + inland basins.");
            lines.add("Biome areas are labels, not exact water areas.");
            lines.add("Most widespread biomes:");
            map.counts().entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(
                10).forEach(e -> lines.add(
                String.format(Locale.ROOT, "%5.1f%%  %s", map.percent(e.getValue()), BiomeMapData.name(e.getKey()))));
        }

        int y = top + 28;
        for (String text : lines) {
            if (y > height - 76) {
                break;
            }

            line(g, text, legendX, y, width - legendX - 12, 0xFFCBD5C6);
            y += 13;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {

        g.fill(0, 0, width, height, 0xFF141818);
        g.fill(left, top, left + mapSize, top + mapSize, 0xFF151D19);
        if (map != null) {
            texture();
            int dx = dragged ? (int) dragX : 0;
            int dy = dragged ? (int) dragY : 0;
            g.enableScissor(left, top, left + mapSize, top + mapSize);
            g.blit(TEXTURE, left + dx, top + dy, left + mapSize + dx, top + mapSize + dy, 0, 1, 0, 1);
            for (int i = 1; i < 4; i++) {
                int offset = i * mapSize / 4;
                g.fill(left + offset + dx, top + dy, left + offset + 1 + dx, top + mapSize + dy, 0x22FFFFFF);
                g.fill(left + dx, top + offset + dy, left + mapSize + dx, top + offset + 1 + dy, 0x22FFFFFF);
            }

            if (showWaypoints) {
                for (var w : waypoints) {
                    if (w.dimension().equals("minecraft:overworld")) {
                        marker(g, (int) w.x(), (int) w.z(), 0xFFFFD77A, 2);
                    }
                }
            }

            if (minecraft.player != null && minecraft.player.level().dimension() == Level.OVERWORLD) {
                marker(g, minecraft.player.blockPosition().getX(), minecraft.player.blockPosition().getZ(), 0xFFFFFFFF,
                    4);
            }

            if (selected) {
                marker(g, selectedX, selectedZ, 0xFFFF6C61, 4);
            }

            g.disableScissor();
            line(g, "N ^", left + 3, top + 3, 40, 0xFFFFFFFF);
            String line1 = "Centre " + map.centreX() + ", " + map.centreZ() + " | " + map.span() + " blocks", line2 = "Click: select | drag: pan | scroll: zoom", line3 = "Predicted saved settings; existing chunks may differ.";
            if (inside(mx, my) && !dragged) {
                int x = (mx - left) * map.size() / mapSize, z = (my - top) * map.size() / mapSize;
                line1 = "X " + map.x(x) + " / Z " + map.z(z);
                if (slice.underground()) {
                    line1 += " | slice Y " + slice.y();
                }
                else {
                    line1 += " | ground Y ~" + Math.round(map.height(x, z));
                }

                line2 = BiomeMapData.name(map.biome(x, z));
                if (!slice.underground()) {
                    line2 += " | " + map.family(x, z).label;
                }

                var w = waypointAt(mx, my);
                if (w != null) {
                    line3 = "Waypoint: " + w.name();
                }
                else if (showLoaded && coverage != null) {
                    if (coverage.contains(Math.floorDiv(map.x(x), 16), Math.floorDiv(map.z(z), 16))) {
                        line3 = "Generated chunk at sample";
                    }
                    else {
                        line3 = "Not generated at sample";
                    }
                }
            }

            if (slice.underground()) {
                line3 = "Biome territory at Y" + slice.y() + "; includes rock. Existing chunks may differ.";
            }

            boolean regionTooltip = false;
            if (sidebar == Sidebar.REGIONS && regionOverlay != null) {
                line3 = "Applied settings only; colours blend in mixed areas. Existing chunks may differ.";
                if (inside(mx, my) && !dragged) {
                    int px = (mx - left) * map.size() / mapSize;
                    int pz = (my - top) * map.size() / mapSize;
                    if (regionOverlay.matches(map.biome(px, pz))) {
                        var sample = regionOverlay.sample(map.x(px), map.z(pz));
                        line2 = "Region " + Long.toUnsignedString(sample.regionKey(), 16) + " / " + sample.variant();
                        line3 = regionOverlay.describe(map.x(px), map.z(pz));
                        var tooltip = Component.literal(BiomeMapData.name(regionBiome) + "\n"
                            + line2 + "\n" + line3.replace(" | ", "\n")
                            + "\nApplied prediction; existing chunks may differ.");
                        regionTooltip = true;
                        g.setTooltipForNextFrame(font, font.split(tooltip, Math.min(320, width - 24)), mx, my);
                    }
                }
            }

            if (!compactMap) {
                line(g, line1, left, top + mapSize + 4, mapSize, 0xFFF1F4EF);
                line(g, line2, left, top + mapSize + 15, mapSize, 0xFFBBC8B5);
                line(g, line3, left, top + mapSize + 26, mapSize, 0xFFBBC8B5);
            }
            else if (inside(mx, my) && !dragged && !regionTooltip) {
                var details = WorkbenchText.label(line1 + "\n" + line2 + "\n" + line3);
                g.setTooltipForNextFrame(font, font.split(details, Math.min(300, width - 24)), mx, my);
            }

            if (view == MapTerrain.View.ELEVATION) {
                int y = top + mapSize + (compactMap ? 4 : 39);
                for (int i = 0; i < mapSize; i++) {
                    g.fill(left + i, y, left + i + 1, y + 5,
                        MapTerrain.elevation(-64 + i * 384.0 / Math.max(1, mapSize - 1)));
                }

                for (int level : new int[]{-64, 63, 160, 320}) {
                    String label = level == 63 ? "63 sea" : Integer.toString(level);
                    int px = left + (int) ((level + 64) / 384.0 * (mapSize - 1));
                    g.fill(px, y - 2, px + 1, y + 6, 0xFFCBD5C6);
                    line(g, label, Math.clamp(px - font.width(WorkbenchText.label(label)) / 2, left,
                            left + mapSize - font.width(WorkbenchText.label(label))),
                        y + 7, mapSize, 0xFFCBD5C6);
                }
            }
        }

        if (sidebar == Sidebar.TERRAIN) {
            var families = MapTerrain.Family.values();
            for (int i = legendStart; i < legendEnd; i++) {
                int y = top + 25 + (i - legendStart) * legendPitch + (legendPitch - 7) / 2;
                g.fill(legendX, y, legendX + 8, y + 5, families[i].colour);
            }
        }

        if (sidebar == Sidebar.STATS) {
            statistics(g);
        }

        if (sidebar == Sidebar.REGIONS) {
            regionLegend(g, mx, my);
        }

        if (view == MapTerrain.View.TERRAIN && sidebar == Sidebar.TERRAIN) {
            line(g, "Approx. dominant blend; not exact boundaries", legendX, height - 81, width - legendX - 12,
                0xFFBBC8B5);
        }

        line(g, showLoaded && !coverageStatus.isBlank() ? coverageStatus : status, 8, mapFooter(), width - 16,
            0xFFBBC8B5);
        String mapNotice = notice;
        if (notice.isBlank()) {
            if (loading) {
                mapNotice = "Sampling only - no chunks generated";
            }
            else if (compactMap && map != null) {
                mapNotice = "Centre " + map.centreX() + ", " + map.centreZ() + " | Hover for details | Drag to pan";
            }
            else {
                mapNotice = "White: player | gold: waypoint | red: selected";
            }
        }

        line(g, mapNotice, 8, height - 51, width - 16, 0xFFDDCC9E);
        if (selected) {
            line(g, "Target: " + selectedX + ", " + slice.teleportY() + ", " + selectedZ, 8, height - 21, width - 274,
                0xFFF1F4EF);
        }

        super.extractRenderState(g, mx, my, delta);
    }

    @Override
    public void removed() {

        closed = true;
        cancel();
        cancelCoverage();
        mouseDown = false;
        dragged = false;
        if (texture != null) {
            minecraft.getTextureManager().release(TEXTURE);
            texture = null;
        }

        super.removed();
    }
}
