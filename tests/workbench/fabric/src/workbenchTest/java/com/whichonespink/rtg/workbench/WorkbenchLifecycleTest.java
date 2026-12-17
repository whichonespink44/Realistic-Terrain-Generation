package com.whichonespink.rtg.workbench;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.tree.ArgumentCommandNode;

import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

import com.whichonespink.rtg.test.CheckReport;
import com.whichonespink.rtg.workbench.diagnostics.CacheDiagnostics;
import com.whichonespink.rtg.workbench.diagnostics.ServerProfiling;
import com.whichonespink.rtg.workbench.diagnostics.ShoreAudit;
import com.whichonespink.rtg.workbench.fabric.FabricWorkbenchServerHooks;
import com.whichonespink.rtg.workbench.map.MapChunkCoverage;
import com.whichonespink.rtg.workbench.nursery.TreeNursery;
import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;
import com.whichonespink.rtg.workbench.pregeneration.ChunkPregenerator;
import com.whichonespink.rtg.workbench.pregeneration.PregenerationAccess;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldDefaults;

/**
 * Checks callback registration, direct Fabric forwarding and cleanup in an isolated process.
 */
public final class WorkbenchLifecycleTest {

    private static final CapturedHooks DEFAULTS = new CapturedHooks();

    public static void main(String[] args) throws Exception {

        CheckReport report = new CheckReport("Workbench lifecycle",
            Path.of(System.getProperty("rtg.tests.html", "build/reports/workbench-lifecycle/index.html")),
            Path.of(System.getProperty("rtg.tests.xml", "build/test-results/workbench-lifecycle/TEST.xml")),
            List.of("Diagnostics fixture setup", "Callback registration", "Bootstrap registration",
                "Pregeneration registration", "Commands and nursery", "Lifecycle cleanup", "Event forwarding"));
        try {
            report.start("Diagnostics fixture setup");
            Path diagnostics = Path.of("performance.properties").toAbsolutePath();
            Files.writeString(diagnostics, "enabled=true\n");
            System.setProperty("rtg.diagnostics.settings", diagnostics.toString());
            report.passed();

            report.start("Callback registration");
            var hooks = new CapturedHooks();
            CacheDiagnostics.register(hooks);
            WorkbenchWorldDefaults.register(hooks);
            MapChunkCoverage.register(hooks);
            ServerProfiling.register(hooks);
            check(hooks.order.equals(List.of("tick", "stopping", "starting", "started", "stopped", "stopped",
                "load", "unload", "tick")), "callback phases and registration order");
            report.passed();

            report.start("Bootstrap registration");
            bootstrapRegistration();
            report.passed();

            report.start("Pregeneration registration");
            pregenerationRegistration();
            report.passed();

            report.start("Commands and nursery");
            commandsAndNursery();
            report.passed();

            report.start("Lifecycle cleanup");
            cleanup();
            report.passed();

            report.start("Event forwarding");
            forwarding();
            report.passed();

            report.complete();
        }
        catch (Exception | Error failure) {
            report.failed(failure);
            throw failure;
        }

        System.out.println("WORKBENCH LIFECYCLE PASS: registration, forwarding, exception propagation and cleanup");
    }

    private static void bootstrapRegistration() throws Exception {

        var hooks = new CapturedHooks();
        Workbench.register(hooks, new TicketRegistration(hooks), WorkbenchLifecycleTest::unavailableTicket);
        check(hooks.order.equals(List.of("tick", "stopping", "starting", "started", "stopped",
                "started", "stopped", "join", "ticket", "started", "tick", "stopping", "stopped", "load", "unload",
                "commands", "tick", "stopped")),
            "bootstrap keeps ticket registration between nursery and pregeneration hooks");
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        var registry = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        hooks.commands.getFirst().register(dispatcher, Commands.createValidationContext(registry),
            Commands.CommandSelection.ALL);
        var excavate = dispatcher.getRoot().getChild("rtg").getChild("excavate");
        var radius = (ArgumentCommandNode<?, ?>) excavate.getChild("radius");
        var bounds = (IntegerArgumentType) radius.getType();
        check(bounds.getMinimum() == 1 && bounds.getMaximum() == 128, "Excavation radius is bounded");
        check(radius.getCommand() == null && radius.getChild("keep").getCommand() != null,
            "Excavation requires an explicit block to keep");

        try (var stream = Workbench.class.getResourceAsStream("Workbench.class")) {
            String bytecode = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
            check(!bytecode.contains("net/fabricmc/") && !bytecode.contains("workbench/fabric/")
                && !bytecode.contains("net/minecraft/client/"), "bootstrap is loader-neutral and server-safe");
        }
    }

    private record TicketRegistration(CapturedHooks hooks) implements Runnable {

        @Override
        public void run() {

            check(hooks.order.equals(List.of("tick", "stopping", "starting", "started", "stopped",
                "started", "stopped", "join")), "ticket registration sees only the preceding hooks");
            hooks.order.add("ticket");
        }
    }

    private static void pregenerationRegistration() throws Exception {

        var hooks = new CapturedHooks();
        ChunkPregenerator.register(hooks, WorkbenchLifecycleTest::unavailableTicket);
        check(hooks.order.equals(List.of("started", "tick", "stopping")), "pregeneration callback order");
        check(!PregenerationAccess.UNAVAILABLE.canCommand(null)
            && !PregenerationAccess.UNAVAILABLE.isPublished(null), "server-safe access defaults");
        try (var stream = ChunkPregenerator.class.getResourceAsStream("ChunkPregenerator.class")) {
            String bytecode = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
            for (String dependency : List.of("net/minecraft/client/", "net/fabricmc/", "WorkbenchWorldAccess",
                "WorldRegeneration", "ClientPregenerationAccess")) {
                check(!bytecode.contains(dependency), "controller doesn't link " + dependency);
            }
        }
    }

    private static TicketType unavailableTicket() {

        throw new AssertionError("Ticket resolved before registry lifecycle completed");
    }

    private static void commandsAndNursery() throws Exception {

        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var hooks = new CapturedHooks();
        TreeNursery.register(hooks);
        ShoreAudit.register(hooks);
        check(hooks.order.equals(List.of("started", "stopped", "join", "commands", "tick", "stopped")),
            "nursery and audit callback phases and order");
        var first = new CommandDispatcher<CommandSourceStack>();
        var second = new CommandDispatcher<CommandSourceStack>();
        var registration = hooks.commands.getFirst();
        registration.register(first, null, Commands.CommandSelection.ALL);
        registration.register(second, null, Commands.CommandSelection.DEDICATED);
        for (var dispatcher : List.of(first, second)) {
            var root = dispatcher.getRoot().getChild("rtgshoreaudit");
            check(root != null && root.getChildren().size() == 1, "command registered on each dispatcher");
            var x = root.getChild("x");
            var z = x.getChild("z");
            for (var node : List.of(x, z)) {
                var type = (IntegerArgumentType) ((ArgumentCommandNode<?, ?>) node).getType();
                check(type.getMinimum() == -29999000 && type.getMaximum() == 29999000,
                    "audit coordinate bounds retained");
            }

            check(z.getCommand() != null && x.getCommand() == null, "both coordinates required");
        }

        hooks.stopped.getLast().accept(null);
        var active = ShoreAudit.class.getDeclaredField("active");
        active.setAccessible(true);
        check(active.get(null) == null, "idle audit cleanup");
        var forwarded = new ArrayList<Commands.CommandSelection>();
        FabricWorkbenchServerHooks.INSTANCE.commands(new CommandDelivery(first, forwarded));
        CommandRegistrationCallback.EVENT.invoker().register(first, null, Commands.CommandSelection.ALL);
        CommandRegistrationCallback.EVENT.invoker().register(first, null, Commands.CommandSelection.DEDICATED);
        check(forwarded.equals(List.of(Commands.CommandSelection.ALL, Commands.CommandSelection.DEDICATED)),
            "command rebuilds forwarded without caching");
    }

    private record CommandDelivery(CommandDispatcher<CommandSourceStack> expected,
                                   List<Commands.CommandSelection> seen) implements WorkbenchServerHooks.CommandRegistration {

        @Override
        public void register(CommandDispatcher<CommandSourceStack> dispatcher,
                             CommandBuildContext build, Commands.CommandSelection selection) {

            check(dispatcher == expected && build == null, "command arguments forwarded unchanged");
            seen.add(selection);
        }
    }

    public static void nurseryAndCommands(MinecraftServer server) throws Exception {

        var hooks = new CapturedHooks();
        TreeNursery.register(hooks);
        var level = server.overworld();
        check(TreeNursery.isWorld(level), "disposable fixture is a nursery");
        var report = TreeNursery.current;
        check(report != null && report.specimens().size() == 20, "nursery prepared all specimens");
        Path path = server.getWorldPath(LevelResource.ROOT).resolve("rtg-workbench/nursery-results.json");
        byte[] original = Files.readAllBytes(path);
        hooks.started.getFirst().accept(server);
        check(Arrays.equals(original, Files.readAllBytes(path)), "existing report isn't rewritten");
        check(TreeNursery.current.equals(report), "existing report reused");
        var profile = new GameProfile(UUID.fromString("bb7d24b3-63a1-4a3e-8e09-067120f7fa41"), "HookFixture");
        var player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        player.connection = new ServerGamePacketListenerImpl(server, connection, player,
            CommonListenerCookie.createInitial(profile, false));
        var command = server.getCommands().getDispatcher().getRoot().getChild("rtgshoreaudit");
        check(command != null && command.canUse(server.createCommandSourceStack()), "audit available to server");
        check(!command.canUse(player.createCommandSourceStack()), "audit denies unprivileged player");
        ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(player.connection, null, server);
        check(player.entityTags().contains("rtg_nursery_visited") && player.isCreative()
            && player.getAbilities().flying, "first join sets visitor tag, creative and flight");
        var specimen = report.specimens().getFirst();
        check(player.getX() == specimen.x() + .5, "first join positions visitor at first specimen");
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().flying = false;
        double x = player.getX();
        ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(player.connection, null, server);
        check(!player.isCreative() && !player.getAbilities().flying && player.getX() == x,
            "repeat join leaves player state unchanged");
        var other = new ServerPlayer(server, server.getLevel(Level.NETHER), profile, ClientInformation.createDefault());
        hooks.joins.getFirst().accept(other);
        check(!other.entityTags().contains("rtg_nursery_visited"), "normal dimension join is ignored");
        hooks.stopped.getFirst().accept(server);
        check(TreeNursery.current == null, "nursery report cleared on stop");
        System.out.println(
            "NURSERY HOOKS PASS: report reuse, join forwarding, first/repeat visitors and command permission");
    }

    private static void forwarding() {

        var seen = new ArrayList<String>();
        var hooks = FabricWorkbenchServerHooks.INSTANCE;
        Thread owner = Thread.currentThread();
        hooks.starting(new Delivery(seen, "starting", owner));
        hooks.started(new Delivery(seen, "started", owner));
        hooks.stopping(new Delivery(seen, "stopping", owner));
        hooks.stopped(new Delivery(seen, "stopped", owner));
        hooks.endTick(new Delivery(seen, "tick-first", owner));
        hooks.endTick(new Delivery(seen, "tick-second", owner));
        hooks.chunkLoaded(new ChunkDelivery(seen, "load", owner));
        hooks.chunkUnloaded(new ChunkDelivery(seen, "unload", owner));
        ServerLifecycleEvents.SERVER_STARTING.invoker().onServerStarting(null);
        ServerLifecycleEvents.SERVER_STARTED.invoker().onServerStarted(null);
        ServerTickEvents.START_SERVER_TICK.invoker().onStartTick(null);
        check(seen.equals(List.of("starting", "started")), "no start-tick callback");
        ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(null);
        ServerChunkEvents.CHUNK_LOAD.invoker().onChunkLoad(null, null, false);
        ServerChunkEvents.CHUNK_LOAD.invoker().onChunkLoad(null, null, true);
        ServerChunkEvents.CHUNK_UNLOAD.invoker().onChunkUnload(null, null);
        ServerLifecycleEvents.SERVER_STOPPING.invoker().onServerStopping(null);
        check(!seen.contains("stopped"), "stopping doesn't invoke stopped");
        ServerLifecycleEvents.SERVER_STOPPED.invoker().onServerStopped(null);
        check(seen.equals(List.of("starting", "started", "tick-first", "tick-second", "load", "load", "unload",
            "stopping", "stopped")), "synchronous phase and registration order");
        var failure = new IllegalStateException("fixture");
        hooks.endTick(new Throwing(failure));
        try {
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(null);
            throw new AssertionError("Callback failure was swallowed");
        }
        catch (IllegalStateException exception) {
            check(exception == failure, "same callback exception propagates");
        }
    }

    @SuppressWarnings("unchecked")
    private static void cleanup() throws Exception {

        var coverage = new CapturedHooks();
        MapChunkCoverage.register(coverage);
        var liveField = MapChunkCoverage.class.getDeclaredField("LIVE");
        liveField.setAccessible(true);
        var live = (Set<Long>) liveField.get(null);
        live.add(123L);
        var snapshot = MapChunkCoverage.liveSnapshot();
        coverage.stopped.getFirst().accept(null);
        check(MapChunkCoverage.liveSnapshot().isEmpty() && snapshot.contains(123L),
            "coverage clears, snapshot retained");
        coverage.stopped.getFirst().accept(null);
        var diagnostics = new CapturedHooks();
        CacheDiagnostics.register(diagnostics);
        var session = CacheDiagnostics.begin();
        CacheDiagnostics.counts().surfaceQueries = 7;
        diagnostics.stopping.getFirst().accept(null);
        check(CacheDiagnostics.current == null && CacheDiagnostics.counts() == null, "diagnostics session ended");
        var started = session.getClass().getDeclaredField("started");
        started.setAccessible(true);
        Path report = Path.of("debug", "rtg-cache-audit-" + started.getLong(session) + ".json");
        String text = Files.readString(report);
        check(text.contains("server_stop") && text.contains("\"surfaceQueries\": 7"), "final counters reported");
        diagnostics.stopping.getFirst().accept(null);
        check(Files.readString(report).equals(text), "idle stop doesn't rewrite report");
    }

    public static void beforeLevels(MinecraftServer server) {

        WorkbenchWorldDefaults.register(DEFAULTS);
        check(!server.getWorldData().overworldData().isInitialized(), "fixture is a genuinely new world");
        DEFAULTS.starting.getFirst().accept(server);
    }

    public static void afterLevels(MinecraftServer server) {

        var source = server.createCommandSourceStack().withSuppressedOutput();
        check(server.overworld().getDefaultClockTime() == 6000, "captured new world gets noon after initialization");
        server.getCommands().performPrefixedCommand(source, "time set 2345");
        DEFAULTS.started.getFirst().accept(server);
        check(server.overworld().getDefaultClockTime() == 2345, "new-world marker consumed once");
        DEFAULTS.starting.getFirst().accept(server);
        DEFAULTS.started.getFirst().accept(server);
        check(server.overworld().getDefaultClockTime() == 2345, "initialized world retains its time");
        DEFAULTS.stopped.getFirst().accept(server);
        var coverage = new CapturedHooks();
        MapChunkCoverage.register(coverage);
        var chunk = server.overworld().getChunk(0, 0);
        coverage.stopped.getFirst().accept(server);
        coverage.loads.getFirst().accept(server.getLevel(Level.NETHER), chunk);
        check(MapChunkCoverage.liveSnapshot().isEmpty(), "other dimensions aren't tracked");
        coverage.loads.getFirst().accept(server.overworld(), chunk);
        check(MapChunkCoverage.liveSnapshot().contains(chunk.getPos().pack()), "Overworld load tracked");
        coverage.unloads.getFirst().accept(server.getLevel(Level.NETHER), chunk);
        check(MapChunkCoverage.liveSnapshot().contains(chunk.getPos().pack()), "other dimension unload ignored");
        coverage.unloads.getFirst().accept(server.overworld(), chunk);
        check(MapChunkCoverage.liveSnapshot().isEmpty(), "Overworld unload removes coverage");
        System.out.println("WORKBENCH WORLD DEFAULTS PASS: pre-level capture, one-time defaults and initialized world");
    }

    private record Delivery(List<String> seen, String name, Thread owner) implements Consumer<MinecraftServer> {

        @Override
        public void accept(MinecraftServer server) {

            check(Thread.currentThread() == owner && server == null, "server callback thread and argument");
            seen.add(name);
        }
    }

    private record ChunkDelivery(List<String> seen, String name, Thread owner)
        implements BiConsumer<ServerLevel, LevelChunk> {

        @Override
        public void accept(ServerLevel level, LevelChunk chunk) {

            check(Thread.currentThread() == owner && level == null && chunk == null,
                "chunk callback thread and arguments");
            seen.add(name);
        }
    }

    private record Throwing(IllegalStateException failure) implements Consumer<MinecraftServer> {

        @Override
        public void accept(MinecraftServer server) {

            throw failure;
        }
    }

    private static final class CapturedHooks implements WorkbenchServerHooks {

        final List<String> order = new ArrayList<>();
        final List<CommandRegistration> commands = new ArrayList<>();
        final List<Consumer<ServerPlayer>> joins = new ArrayList<>();

        @Override
        public void commands(CommandRegistration callback) {

            order.add("commands");
            commands.add(callback);
        }

        @Override
        public void playerJoined(Consumer<ServerPlayer> callback) {

            order.add("join");
            joins.add(callback);
        }

        final List<BiConsumer<ServerLevel, LevelChunk>> loads = new ArrayList<>();
        final List<BiConsumer<ServerLevel, LevelChunk>> unloads = new ArrayList<>();
        final List<Consumer<MinecraftServer>> starting = new ArrayList<>();
        final List<Consumer<MinecraftServer>> started = new ArrayList<>();
        final List<Consumer<MinecraftServer>> stopping = new ArrayList<>();
        final List<Consumer<MinecraftServer>> stopped = new ArrayList<>();

        @Override
        public void starting(Consumer<MinecraftServer> callback) {

            order.add("starting");
            starting.add(callback);
        }

        @Override
        public void started(Consumer<MinecraftServer> callback) {

            order.add("started");
            started.add(callback);
        }

        @Override
        public void stopping(Consumer<MinecraftServer> callback) {

            order.add("stopping");
            stopping.add(callback);
        }

        @Override
        public void stopped(Consumer<MinecraftServer> callback) {

            order.add("stopped");
            stopped.add(callback);
        }

        @Override
        public void endTick(Consumer<MinecraftServer> callback) {

            order.add("tick");
        }

        @Override
        public void chunkLoaded(BiConsumer<ServerLevel, LevelChunk> callback) {

            order.add("load");
            loads.add(callback);
        }

        @Override
        public void chunkUnloaded(BiConsumer<ServerLevel, LevelChunk> callback) {

            order.add("unload");
            unloads.add(callback);
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
