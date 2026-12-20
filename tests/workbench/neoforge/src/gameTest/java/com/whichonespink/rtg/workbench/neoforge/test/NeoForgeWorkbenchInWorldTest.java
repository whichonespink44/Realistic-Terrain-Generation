package com.whichonespink.rtg.workbench.neoforge.test;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import net.neoforged.neoforge.client.event.ClientTickEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.colour.LiveColourOverlay;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchScreen;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;
import com.whichonespink.rtg.workbench.map.BiomeMapScreen;
import com.whichonespink.rtg.workbench.nursery.NurseryScreen;
import com.whichonespink.rtg.workbench.nursery.TreeCaptureScreen;
import com.whichonespink.rtg.workbench.nursery.TreeCatalogue;
import com.whichonespink.rtg.workbench.nursery.TreeCatalogueScreen;
import com.whichonespink.rtg.workbench.nursery.TreeDetailScreen;
import com.whichonespink.rtg.workbench.nursery.TreeNursery;
import com.whichonespink.rtg.workbench.nursery.TreePresetLibrary;
import com.whichonespink.rtg.workbench.nursery.TreeSpecimenCapture;
import com.whichonespink.rtg.workbench.nursery.TreeThumbnailCache;
import com.whichonespink.rtg.workbench.preview.TerrainPreviewScreen;
import com.whichonespink.rtg.workbench.settings.GenerationSettingsStore;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;
import com.whichonespink.rtg.workbench.waypoint.WaypointScreen;
import com.whichonespink.rtg.workbench.waypoint.Waypoints;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;
import com.whichonespink.rtgtest.workbench.ForestSurfaceCheck;

/**
 * Drives real authoring callbacks in disposable integrated worlds, including close and reopen.
 * Reflection only exposes private controls and preview state for assertions.
 */
public final class NeoForgeWorkbenchInWorldTest {

    private int ticks, stage, entered, section;
    private boolean nursery;
    private String folder, waypoint;
    private WorkbenchScreen screen;
    private IntegratedServer previousServer;
    private CompletableFuture<Integer> forestMarkers;
    private GenerationSettings expected;
    private CompletableFuture<Waypoints.State> waypoints;
    private CompletableFuture<Boolean> nurseryCheck;
    private Biome previewBiome;
    private int originalWater;
    private boolean done;
    private CompletableFuture<List<TreeSpecimenCapture.Snapshot>> treeCapture;

    public NeoForgeWorkbenchInWorldTest() {

        WorkbenchInWorldCheckRun.initialise();
    }

    public void tick(ClientTickEvent.Post event) {

        Minecraft client = Minecraft.getInstance();
        if (done) {
            return;
        }

        try {
            ticks++;
            check(ticks <= 18000 && ticks - entered <= 6000,
                "Workbench acceptance timed out at stage " + stage + ", screen=" + client.gui.screen());
            if (stage == 0 && ticks > 100 && client.gui.overlay() == null && client.gui.screen() instanceof TitleScreen) {
                if (Boolean.getBoolean("rtg.test.workbenchInWorld")) {
                    Path fixture = Path.of(System.getProperty("rtg.test.fixture")).toRealPath();
                    check(GenerationSettingsStore.project().toRealPath().equals(fixture.resolve("source").toRealPath()),
                        "Isolated authoring source");
                    check(RtgPlatform.getGameDir().toRealPath().equals(fixture), "Isolated game directory");
                    check(RtgPlatform.getConfigDir().toAbsolutePath().normalize().equals(fixture.resolve("config")),
                        "Isolated config directory");
                }

                if (Boolean.getBoolean("rtg.test.requireBop")) {
                    check(RtgPlatform.isModLoaded("biomesoplenty"), "Required BOP mod loaded");
                    check(RtgPlatform.isModLoaded("glitchcore"), "Required GlitchCore mod loaded");
                    check(RtgPlatform.isModLoaded("terrablender"), "Required TerraBlender mod loaded");
                }

                WorkbenchInWorldCheckRun.begin("World creation");
                client.options.renderDistance().set(2);
                client.options.framerateLimit().set(60);
                next(1);
                CreateWorldScreen.openFresh(client, NeoForgeWorkbenchInWorldTest::title);
            }
            else if (stage == 1 && client.gui.screen() instanceof CreateWorldScreen creation) {
                var state = creation.getUiState();
                if (nursery) {
                    boolean found = false;
                    for (var preset : state.getNormalPresetList()) {
                        if (preset.preset().unwrapKey().orElseThrow().identifier().toString()
                            .equals("rtg:tree_nursery")) {
                            state.setWorldType(preset);
                            found = true;
                            break;
                        }
                    }

                    check(found, "Nursery preset registered");
                }
                else {
                    check(state.getSettings().selectedDimensions().overworld().getBiomeSource()
                        instanceof RtgBiomeSource, "RTG creation preset");
                }

                state.setName(nursery ? "Workbench nursery acceptance" : "Workbench in-world acceptance");
                state.setSeed("7242026");
                folder = state.getTargetFolder();
                call(creation, "onCreate");
                next(2);
            }
            else if (stage == 2 && client.level != null && client.player != null && ticks - entered > 100) {
                checkWorldDirectory(client);
                if (!nursery && Boolean.getBoolean("rtg.test.requireBop")) {
                    boolean found = false;
                    var source = client.getSingleplayerServer().overworld().getChunkSource().getGenerator().getBiomeSource();
                    for (var biome : source.possibleBiomes()) {
                        if (biome.unwrapKey().orElseThrow().identifier().getNamespace().equals("biomesoplenty")) {
                            found = true;
                            break;
                        }
                    }

                    check(found, "BOP biomes included in authoring world");
                }

                client.player.connection.sendCommand("rtgworkbench");
                next(nursery ? 20 : 3);
            }
            else if (stage == 3 && client.gui.screen() instanceof WorkbenchScreen opened) {
                screen = opened;
                var session = (WorkbenchEditingSession) field(screen, "session");
                check(session.readable(), "Authoring draft readable: " + session.error());
                TreePickerWorkflowTest.run(client, screen, session);
                checkBlockIcons();
                expected = session.draft();
                screen.select(WorkbenchSection.SURFACE);
                next(40);
            }
            else if (stage == 40 && ticks - entered > 24) {
                Screenshot.grab(client.gameDirectory, "workbench-surface.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                var selector = (Button) field(screen, "biomeButton");
                clickBiomeControl(selector.getX() + 5, selector.getY() + 5);
                Object dropdown = field(screen, "dropdown");
                check(dropdown != null, "Biome selector opens in place");
                var search = (EditBox) field(dropdown, "search");
                search.setValue("minecraft:forest");
                next(41);
            }
            else if (stage == 41 && ticks - entered > 6) {
                Screenshot.grab(client.gameDirectory, "workbench-dropdown.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                var selector = (Button) field(screen, "biomeButton");
                clickBiomeControl(selector.getX() + 10, selector.getBottom() + 35);
                check(field(screen, "dropdown") == null && screen.selectedBiome().equals("forest"),
                    "Filtered selection returns to the editor");
                check(screen.section() == WorkbenchSection.SURFACE, "Biome selection preserves the editor section");
                checkSurfaceTargets();
                if (screen.width >= 1000 && screen.height >= 550) {
                    clickTarget("Surface mixes");
                    clickTarget("Surface mixes / 1 of 1 enabled");
                    clickTarget("1. Podzol");
                    check((boolean) field(screen, "sidePanel"), "Mix list beside the inspector");
                    next(42);
                }
                else {
                    next(4);
                }
            }
            else if (stage == 42 && ticks - entered > 15) {
                Screenshot.grab(client.gameDirectory, "workbench-mix.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                clickTarget("< Surface");
                check(((WorkbenchEditingSession) field(screen, "session")).draft().equals(expected),
                    "Inspecting surface mixes leaves the draft unchanged");
                var session = (WorkbenchEditingSession) field(screen, "session");
                clickTarget(session.selectedVariant("minecraft:forest").name());
                next(43);
            }
            else if (stage == 43 && ticks - entered > 15) {
                Screenshot.grab(client.gameDirectory, "workbench-inheritance.png",
                    client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                clickTarget("Inspect 1. Podzol");
                next(44);
            }
            else if (stage == 44 && ticks - entered > 15) {
                Screenshot.grab(client.gameDirectory, "workbench-inherited-mix.png",
                    client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                for (var child : screen.children()) {
                    if (child instanceof Button button) {
                        String label = button.getMessage().getString();
                        check(
                            !label.startsWith("Rule:") && !label.startsWith("Material:") && !label.equals("Remove rule")
                                && !label.equals("Duplicate mix"), "Inherited mixes have no editing actions");
                    }
                }

                clickTarget("< Surface");
                clickTarget("Biome base");
                check(((WorkbenchEditingSession) field(screen, "session")).draft().equals(expected),
                    "Inherited inspection creates no overrides and leaves the base unchanged");
                screen.select(WorkbenchSection.DECORATIONS);
                var session = (WorkbenchEditingSession) field(screen, "session");
                clickTarget(session.selectedVariant("minecraft:forest").name());
                next(45);
            }
            else if (stage == 45 && ticks - entered > 10) {
                Screenshot.grab(client.gameDirectory, "workbench-brushes.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                for (var child : screen.children()) {
                    if (child instanceof Button button && button.getMessage().getString().startsWith("1. ")) {
                        clickTarget(button.getMessage().getString());
                        break;
                    }
                }

                clickTarget("Inspect brush");
                next(48);
            }
            else if (stage == 48 && ticks - entered > 10) {
                Screenshot.grab(client.gameDirectory, "workbench-brush-detail.png",
                    client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                boolean inspected = false;
                for (var child : screen.children()) {
                    if (child instanceof EditBox input && input.getMessage().getString().equals("Brush name")) {
                        check(!input.active, "Inherited brush name is read only");
                        inspected = true;
                    }
                }

                check(inspected, "Inherited brush detail opened");
                clickTarget("< Recipe");
                var session = (WorkbenchEditingSession) field(screen, "session");
                check(session.draft().equals(expected), "Inspection leaves the draft untouched");
                clickTarget("Override entire recipe");
                check(!session.draft().equals(expected), "Override creates a pending edit");
                clickTarget("Biome base");
                check((int) field(screen, "nav") > 0, "Navigation remains visible");
                clickTarget("Review");
                next(46);
            }
            else if (stage == 46 && ticks - entered > 10) {
                Screenshot.grab(client.gameDirectory, "workbench-review.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                boolean visited = false;
                for (var child : screen.children()) {
                    if (child instanceof Button button && button.visible && button.getX() > (int) field(screen, "nav")
                        && button.getMessage().getString().equals("Decorations")) {
                        clickBiomeControl(button.getX() + 5, button.getY() + 5);
                        visited = true;
                        break;
                    }
                }

                var session = (WorkbenchEditingSession) field(screen, "session");
                check(visited && screen.section() == WorkbenchSection.DECORATIONS
                    && session.surfaceVariant("minecraft:forest"), "Review returns to the changed Forest variant");
                session.edit(expected);
                session.surfaceVariant("minecraft:forest", false);
                screen.select(WorkbenchSection.REGIONS);
                next(47);
            }
            else if (stage == 47 && ticks - entered > 10) {
                Screenshot.grab(client.gameDirectory, "workbench-variants.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                next(4);
            }
            else if (stage == 4 && ticks - entered > 5) {
                if (section == 1) {
                    Screenshot.grab(client.gameDirectory, "workbench-world.png", client.gameRenderer.mainRenderTarget(),
                        1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                }

                if (section < WorkbenchSection.values().length) {
                    screen.select(WorkbenchSection.values()[section++]);
                    check(((WorkbenchEditingSession) field(screen, "session")).error().isEmpty(),
                        "Editor section has no error");
                    entered = ticks;
                }
                else {
                    client.gui.setScreen(new BiomeMapScreen(screen));
                    next(5);
                }
            }
            else if (stage == 5 && ticks - entered > 120) {
                check(client.gui.screen() instanceof BiomeMapScreen, "Biome map stays open");
                var map = (BiomeMapScreen) client.gui.screen();
                check(!map.mapStatus().startsWith("Map failed:")
                    && !map.mapStatus().startsWith("Cannot read applied settings:"), map.mapStatus());
                if (map.data() == null) {
                    return;
                }

                Screenshot.grab(client.gameDirectory, "workbench-map.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                client.gui.screen().onClose();
                screen.openTerrainPreview();
                next(6);
            }
            else if (stage == 6 && ticks - entered > 120) {
                check(client.gui.screen() instanceof TerrainPreviewScreen, "Terrain preview stays open");
                check(field(client.gui.screen(), "error") == null,
                    "Terrain preview error: " + field(client.gui.screen(), "error"));
                if (field(client.gui.screen(), "plot") == null) {
                    return;
                }

                Screenshot.grab(client.gameDirectory, "workbench-terrain.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                client.gui.screen().onClose();
                client.gui.setScreen(null);
                waypoints = Waypoints.read(client);
                next(7);
            }
            else if (stage == 7 && waypoints.isDone()) {
                var here = waypoints.join().here();
                waypoint = here.id();
                waypoints = Waypoints.save(client, here);
                next(8);
            }
            else if (stage == 8 && waypoints.isDone()) {
                check(waypoints.join().book().waypoints().size() == 1, "Waypoint saved");
                client.gui.setScreen(new WaypointScreen(null));
                next(49);
            }
            else if (stage == 49 && ticks - entered > 25) {
                check(client.gui.screen() instanceof WaypointScreen, "Waypoint manager stays open");
                Screenshot.grab(client.gameDirectory, "workbench-waypoints.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                client.gui.screen().onClose();
                waypoints = Waypoints.teleport(client, waypoint);
                next(9);
            }
            else if (stage == 9 && waypoints.isDone()) {
                waypoints.join();
                WorkbenchInWorldCheckRun.begin("Colour preview");
                Object session = preview(client);
                call(LiveColourOverlay.class, "cancel");
                check(previewBiome.getSpecialEffects().waterColor() == originalWater, "Preview cancel restores colour");
                check(field(LiveColourOverlay.class, "session") == null, "Preview cancel clears session");
                session = preview(client);
                WorkbenchInWorldCheckRun.begin("Colour save");
                var colours = (BiomeColourSettings) field(session, "colours");
                String selected = (String) field(session, "selected");
                Method change = session.getClass().getDeclaredMethod("change", BiomeColourSettings.class);
                change.setAccessible(true);
                change.invoke(session, colours.with(selected, BiomeColourSettings.Field.GRASS, "#B3AC50"));
                call(session, "save");
                check((previewBiome.getSpecialEffects().waterColor() & 0xffffff) == 0x234567,
                    "Save retains the displayed water colour");
                check((previewBiome.getSpecialEffects().grassColorOverride().orElseThrow() & 0xffffff) == 0xB3AC50,
                    "Save flushes the latest grass edit before closing");
                LiveColourOverlay.open(client);
                Object reopened = field(LiveColourOverlay.class, "session");
                var retained = (BiomeColourSettings) field(reopened, "colours");
                check("#B3AC50".equals(retained.rule(selected, BiomeColourSettings.Field.GRASS)),
                    "Reopening retains the saved grass colour");
                call(LiveColourOverlay.class, "cancel");
                check((previewBiome.getSpecialEffects().grassColorOverride().orElseThrow() & 0xffffff) == 0xB3AC50,
                    "Cancelling a reopened editor preserves the previous save");
                next(10);
            }
            else if (stage == 10) {
                Object colourSession = field(LiveColourOverlay.class, "session");
                if (colourSession != null) {
                    check((boolean) field(colourSession, "saving")
                            || ((String) field(colourSession, "error")).isEmpty(),
                        "Colour save: " + field(colourSession, "error"));
                    return;
                }

                var server = client.getSingleplayerServer();
                var saved = GenerationSettingsStore.read(server.overworld().getSeed(), server);
                check(saved.decorations().equals(expected.decorations()), "Colour save preserves recipes");
                check(!saved.colours().equals(expected.colours()), "Colour save persists edit");
                expected = saved.withElevation(saved.elevation() + 0.125);
                client.gui.setScreen(new WorkbenchScreen());
                screen = (WorkbenchScreen) client.gui.screen();
                var editing = (WorkbenchEditingSession) field(screen, "session");
                checkWorldDirectory(client);
                WorkbenchInWorldCheckRun.begin("Apply");
                previousServer = server;
                var before = WorldSettingsSnapshot.applied(server);
                editing.edit(expected);
                Button apply = (Button) field(screen, "apply");
                check(apply.active, "Apply enabled");
                apply.onPress(null);
                check(!WorldRegeneration.busy() && client.getSingleplayerServer() == server,
                    "Apply keeps the world open");
                check(WorldSettingsSnapshot.applied(server).equals(before), "Apply preserves the running settings");
                check(GenerationSettingsStore.source(GenerationSettingsStore.project()).equals(expected),
                    "Apply writes the draft to the fixture");

                WorkbenchInWorldCheckRun.begin("Apply & Reload");
                expected = ForestSurfaceCheck.withMarker(expected);
                editing.edit(expected);
                Button reload = (Button) field(screen, "reload");
                check(reload.active, "Apply & Reload enabled");
                reload.onPress(null);
                check(WorldRegeneration.busy(), "Apply & Reload starts regeneration");
                next(11);
            }
            else if (stage == 11) {
                check(!WorldRegeneration.phase.equals("FAILED"), "Regeneration: " + WorldRegeneration.failure);
                if (WorldRegeneration.phase.equals("COMPLETE") && client.player != null) {
                    var server = client.getSingleplayerServer();
                    checkWorldDirectory(client);
                    check(server != previousServer, "Integrated server replaced");
                    check(WorldSettingsSnapshot.applied(server).equals(expected),
                        "Complete draft applied after reopen");
                    check(GenerationSettingsStore.read(server.overworld().getSeed(), server).equals(expected),
                        "Saved authoring draft preserved");
                    check(GenerationSettingsStore.source(GenerationSettingsStore.project()).equals(expected),
                        "Apply & Reload writes the updated source");
                    forestMarkers = server.submit(new ForestSurfaceCheck(server));
                    next(13);
                }
            }
            else if (stage == 13 && forestMarkers.isDone()) {
                check(forestMarkers.join() > 0, "Fresh Forest terrain uses the saved mix");
                preview(client);
                disconnect(client);
                next(12);
            }
            else if (stage == 12 && disconnected(client)) {
                check(field(LiveColourOverlay.class, "session") == null, "Disconnect clears live preview");
                check(field(LiveColourOverlay.class, "panel") == null, "Disconnect clears colour panel");
                System.out.println("NEOFORGE WORKBENCH AUTHORING PASS");
                WorkbenchInWorldCheckRun.begin("Nursery creation");
                nursery = true;
                next(1);
                CreateWorldScreen.openFresh(client, NeoForgeWorkbenchInWorldTest::title);
            }
            else if (stage == 20 && client.gui.screen() instanceof NurseryScreen) {
                check(TreeNursery.current != null && TreeNursery.current.specimens().size() == 20,
                    "Nursery generates twenty specimens");
                var server = client.getSingleplayerServer();
                nurseryCheck = server.submit(new NurseryJoinCheck(server));
                next(21);
            }
            else if (stage == 21 && nurseryCheck.isDone()) {
                check(nurseryCheck.join(), "First nursery join enables creative flight and visited marker");
                client.gui.setScreen(null);
                treeCapture = client.getSingleplayerServer().submit(
                    new TreeCaptureTest(client.getSingleplayerServer()));
                next(27);
            }
            else if (stage == 27 && treeCapture.isDone()) {
                TreeCaptureTest.render(client, treeCapture.join());
                ChatScreen chat = new ChatScreen("", false);
                client.gui.setScreen(chat);
                chat.handleChatInput("/rtgworkbench nursery", false);
                check(client.gui.screen() == chat, "Nursery command defers opening until chat closes");
                client.gui.setScreen(null);
                next(28);
            }
            else if (stage == 28 && ticks - entered > 2) {
                check(client.gui.screen() instanceof TreeCaptureScreen, "Nursery screen survives chat submission");
                client.gui.screen().onClose();
                check(!(client.gui.screen() instanceof ChatScreen), "Closing nursery does not restore submitted chat");
                var catalogue = new TreeCatalogueScreen(null);
                check(catalogue instanceof WorkbenchPanel, "Catalogue suppresses the debug overlay");
                client.gui.setScreen(catalogue);
                next(29);
            }
            else if (stage == 29 && ticks - entered > 20) {
                var first = TreeCatalogue.entries("").getFirst();
                if (TreeThumbnailCache.image(first.tree()) != null
                    && TreeThumbnailCache.image(TreeCatalogue.entries("").get(2).tree()) != null) {
                    Screenshot.grab(client.gameDirectory, "tree-catalogue.png", client.gameRenderer.mainRenderTarget(),
                        1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                    next(30);
                }
            }
            else if (stage == 30 && ticks - entered > 20) {
                var first = TreeCatalogue.entries("").getFirst();
                var image = TreeThumbnailCache.image(first.tree());
                client.gui.screen().onClose();
                client.gui.setScreen(new TreeCatalogueScreen(null));
                check(image.equals(TreeThumbnailCache.image(first.tree())),
                    "Reopening catalogue retains cached images");
                TreeThumbnailCache.invalidate(client);
                check(TreeThumbnailCache.image(first.tree()) == null, "Invalidation releases thumbnails");
                client.gui.setScreen(
                    new TreeDetailScreen(null, TreeBrushSettings.Variant.defaults(first.tree()), null));
                next(31);
            }
            else if (stage == 31 && client.gui.screen() instanceof TreeDetailScreen detail && detail.previewReady()) {
                var ranges = (Map<?, ?>) field(detail, "ranges");
                for (var input : ranges.keySet()) {
                    detail.setFocused((EditBox) input);
                    var message = detail.getClass().getDeclaredMethod("footerMessage");
                    message.setAccessible(true);
                    String text = (String) message.invoke(detail);
                    check(text.contains(" to "), "Focused numeric field shows range before editing: " + text);
                }

                detail.setFocused(null);
                next(33);
            }
            else if (stage == 33 && ticks - entered > 10 && client.gui.screen() instanceof TreeDetailScreen detail) {
                Screenshot.grab(client.gameDirectory, "tree-detail.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                detail.mouseScrolled(40, 60, 0, 2);
                next(32);
            }
            else if (stage == 32 && ticks - entered > 20 && client.gui.screen() instanceof TreeDetailScreen detail
                && detail.previewReady()) {
                detail.onClose();
                var library = TreePresetLibrary.forGame(client.gameDirectory.toPath());
                library.create("Tall oak specimen", TreeBrushSettings.Variant.defaults(TreeType.QUERCUS_ROBUR)
                    .minHeight(17).maxHeight(23), 42L);
                library.create("Leafless oak specimen", TreeBrushSettings.Variant.defaults(TreeType.QUERCUS_ROBUR)
                    .leaves(false), 99L);
                var catalogue = new TreeCatalogueScreen(null);
                client.gui.setScreen(catalogue);
                catalogue.setFilter(true);
                next(34);
            }
            else if (stage == 34 && ticks - entered > 20) {
                boolean ready = true;
                for (var entry : TreePresetLibrary.forGame(client.gameDirectory.toPath()).entries()) {
                    var preset = entry.preset();
                    ready &= TreeThumbnailCache.image(
                        new TreeThumbnailCache.Key(preset.variant(), preset.seed())) != null;
                }

                if (ready) {
                    next(35);
                }
            }
            else if (stage == 35 && ticks - entered > 10) {
                Screenshot.grab(client.gameDirectory, "tree-presets.png", client.gameRenderer.mainRenderTarget(),
                    1, NeoForgeWorkbenchInWorldTest::catalogueScreenshot);
                client.gui.screen().onClose();
                disconnect(client);
                next(22);
            }
            else if (stage == 22 && disconnected(client)) {
                check(TreeNursery.current == null, "Nursery stop clears report");
                next(23);
                client.createWorldOpenFlows().openWorld(folder, NeoForgeWorkbenchInWorldTest::title);
            }
            else if (stage == 23 && client.player != null && ticks - entered > 100) {
                check(TreeNursery.current != null && TreeNursery.current.specimens().size() == 20,
                    "Nursery saved report restored");
                client.player.connection.sendCommand("rtgworkbench");
                next(24);
            }
            else if (stage == 24 && client.gui.screen() instanceof NurseryScreen) {
                disconnect(client);
                next(25);
            }
            else if (stage == 25 && disconnected(client)) {
                System.out.println(
                    "NEOFORGE WORKBENCH INWORLD PASS: editors, maps, waypoints, colours, regeneration, nursery");
                done = true;
                WorkbenchInWorldCheckRun.shutdown();
                next(26);
                client.stop();
            }
        }
        catch (Exception | Error failure) {
            done = true;
            var contextual = new AssertionError("Workbench in-world stage " + stage, failure);
            WorkbenchInWorldCheckRun.failed(contextual);
            client.stop();
            throw contextual;
        }
    }

    @SuppressWarnings("unchecked")
    private Object preview(Minecraft client) throws Exception {

        LiveColourOverlay.open(client);
        Object session = field(LiveColourOverlay.class, "session");
        check(session != null, "Live colour overlay opens");
        String selected = (String) field(session, "selected");
        previewBiome = ((Map<String, Biome>) field(session, "biomes")).get(selected);
        originalWater = previewBiome.getSpecialEffects().waterColor();
        var colours = (BiomeColourSettings) field(session, "colours");
        Method change = session.getClass().getDeclaredMethod("change", BiomeColourSettings.class);
        change.setAccessible(true);
        change.invoke(session, colours.with(selected, BiomeColourSettings.Field.WATER, "#234567"));
        call(session, "flush");
        check((previewBiome.getSpecialEffects().waterColor() & 0xffffff) == 0x234567,
            "Preview updates real biome colour");
        return session;
    }

    private record NurseryJoinCheck(IntegratedServer server) implements Supplier<Boolean> {

        @Override
        public Boolean get() {

            var player = server.getPlayerList().getPlayers().getFirst();
            return TreeNursery.isWorld(server.overworld()) && player.entityTags().contains("rtg_nursery_visited")
                && player.isCreative() && player.getAbilities().flying;
        }
    }

    private void next(int value) {

        String group = switch (value) {
            case 3, 4 -> "Editor sections";
            case 5 -> "Biome map";
            case 6 -> "Terrain preview";
            case 7, 8, 9 -> "Waypoints";
            case 12 -> "Disconnect cleanup";
            case 20, 21 -> "Nursery join";
            case 23, 24 -> "Nursery reopen";
            case 25 -> "Nursery cleanup";
            default -> null;
        };
        if (group != null) {
            WorkbenchInWorldCheckRun.begin(group);
        }

        stage = value;
        entered = ticks;
        System.out.println("WORKBENCH INWORLD stage=" + value);
    }

    private void checkSurfaceTargets() throws Exception {

        var session = (WorkbenchEditingSession) field(screen, "session");
        var draft = session.draft();
        String key = "minecraft:forest";
        String name = session.selectedVariant(key).name();
        clickTarget(name);
        check(session.surfaceVariant(key), "Variant tab opens the independent surface target");
        clickTarget("Biome base");
        check(!session.surfaceVariant(key), "Base tab restores the shared surface target");
        check(session.draft().equals(draft), "Switching surface targets preserves the draft");
    }

    private void clickTarget(String name) {

        for (var child : screen.children()) {
            if (child instanceof Button button && button.visible && button.getMessage().getString().equals(name)) {
                clickBiomeControl(button.getX() + 5, button.getY() + 5);
                return;
            }
        }

        throw new AssertionError("Missing surface target " + name);
    }

    private void clickBiomeControl(int x, int y) {

        var event = new MouseButtonEvent(x, y, new MouseButtonInfo(0, 0));
        screen.mouseClicked(event, false);
        screen.mouseReleased(event);
    }

    private static void catalogueScreenshot(Component message) {

        System.out.println("CATALOGUE SCREENSHOT " + message.getString());
    }

    private static void checkWorldDirectory(Minecraft client) throws Exception {

        if (!Boolean.getBoolean("rtg.test.workbenchInWorld")) {
            return;
        }

        Path saves = Path.of(System.getProperty("rtg.test.fixture")).toRealPath().resolve("saves").toRealPath();
        Path world = client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toRealPath();
        check(world.startsWith(saves) && !world.equals(saves), "World belongs to the disposable fixture");
    }

    private boolean disconnected(Minecraft client) {

        return client.level == null && client.getSingleplayerServer() == null && ticks - entered > 30;
    }

    private static void disconnect(Minecraft client) {

        client.level.disconnect(Component.literal("Workbench acceptance"));
        client.disconnectWithSavingScreen();
    }

    private void checkBlockIcons() throws Exception {

        Method choice = WorkbenchScreen.class.getDeclaredMethod("choiceButton", String.class, Runnable.class);
        choice.setAccessible(true);
        check(blockIcon(choice, "andesite").is(Items.ANDESITE), "Normal block icon");
        check(blockIcon(choice, "attached_melon_stem").is(Items.MELON_SEEDS), "Attached melon stem icon");
        check(blockIcon(choice, "attached_pumpkin_stem").is(Items.PUMPKIN_SEEDS), "Attached pumpkin stem icon");
        check(blockIcon(choice, "cave_air").isEmpty(), "Itemless blocks keep the icon column");
    }

    private ItemStack blockIcon(Method choice, String name) throws Exception {

        Runnable action = screen::onClose;
        Object button = choice.invoke(screen, "Block / minecraft:" + name, action);
        return (ItemStack) field(button, "icon");
    }

    private static void title() {

        Minecraft.getInstance().gui.setScreen(new TitleScreen());
    }

    private static Object field(Object owner, String name) throws Exception {

        Class<?> type = owner instanceof Class<?> c ? c : owner.getClass();
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner instanceof Class<?> ? null : owner);
    }

    private static void call(Object owner, String name) throws Exception {

        Class<?> type = owner instanceof Class<?> c ? c : owner.getClass();
        Method method = type.getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(owner instanceof Class<?> ? null : owner);
    }

    private static void check(boolean passed, String message) {

        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
