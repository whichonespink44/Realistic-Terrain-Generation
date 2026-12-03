package com.whichonespink.rtg.test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * Owns both JVMs for a client scenario, including readiness, bounded waits and failure cleanup.
 * Child milestones belong to one invocation and never replace successful process exits.
 */
public final class ClientServerCheck {

    private final Path fixture;
    private final String invocation;
    private final long deadline;
    private final boolean climate;
    private volatile Process server;
    private volatile Process client;

    private ClientServerCheck(Path fixture, String invocation, int seconds, boolean climate) {

        this.climate = climate;
        this.fixture = fixture;
        this.invocation = invocation;
        deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
    }

    public static void main(String[] args) throws Exception {

        var runner = new ClientServerCheck(Path.of(args[0]), args[1], Integer.parseInt(args[4]),
            args.length > 5 && Boolean.parseBoolean(args[5]));
        String title = runner.climate ? "NeoForge climate synchronisation" : "NeoForge multiplayer client";
        var report = new CheckReport(title, Path.of(args[2]), Path.of(args[3]),
            List.of("Server readiness", "Config screen", "Snow resource pack", runner.connectionGroup(false),
                "First disconnect", runner.connectionGroup(true), "Final disconnect", "Client shutdown", "Server shutdown"));
        Thread hook = new Thread(runner::forceCleanup, "client-test-cleanup");
        Runtime.getRuntime().addShutdownHook(hook);
        try {
            runner.run(report);
            report.complete();
        }
        catch (Exception | Error exception) {
            report.failed(exception);
            throw exception;
        }
        finally {
            runner.forceCleanup();
            Runtime.getRuntime().removeShutdownHook(hook);
        }
    }

    private void run(CheckReport report) throws Exception {

        report.start("Server readiness");
        server = launch("server");
        awaitSignal("ready", false);
        report.passed();
        report.start("Config screen");
        client = launch("client");
        String[] groups = {"Config screen", "Snow resource pack", connectionGroup(false), "First disconnect",
            connectionGroup(true), "Final disconnect"};
        for (int i = 0; i < groups.length; i++) {
            if (i > 0) {
                report.start(groups[i]);
            }

            awaitSignal("client-" + i, true);
            report.passed();
        }

        report.start("Client shutdown");
        awaitExit(client, "Client");
        report.passed();
        report.start("Server shutdown");
        server.outputWriter(StandardCharsets.UTF_8).write("stop\n");
        server.outputWriter(StandardCharsets.UTF_8).flush();
        awaitExit(server, "Server");
        requireSignal("server-stopped");
        report.passed();
    }

    private String connectionGroup(boolean reconnect) {

        String name = reconnect ? "Reconnect" : "First connection";
        if (climate) {
            return name + " with climate sync and native swatch";
        }

        return name;
    }

    private Process launch(String side) throws IOException {

        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(fixture.resolve(side + ".properties"))) {
            properties.load(input);
        }

        List<String> command = new ArrayList<>();
        for (int i = 0; i < Integer.parseInt(properties.getProperty("count")); i++) {
            command.add(properties.getProperty("arg." + i));
        }

        var builder = new ProcessBuilder(command).directory(fixture.resolve(side).toFile())
            .redirectErrorStream(true).redirectOutput(fixture.resolve(side + ".log").toFile());
        for (String name : properties.stringPropertyNames()) {
            if (name.startsWith("env.")) {
                builder.environment().put(name.substring(4), properties.getProperty(name));
            }
        }

        builder.environment().put("RTG_TEST_OWNER_PID", Long.toString(ProcessHandle.current().pid()));
        Process process = builder.start();
        try {
            Files.writeString(fixture.resolve(side + ".pid"), Long.toString(process.pid()));
            return process;
        }
        catch (IOException exception) {
            terminate(process);
            throw exception;
        }
    }

    private void awaitSignal(String name, boolean checkClient) throws Exception {

        while (!Files.isRegularFile(fixture.resolve(name))) {
            if (!server.isAlive()) {
                throw new IllegalStateException("Server exited before " + name + ". See " + fixture);
            }

            if (checkClient && !client.isAlive()) {
                throw new IllegalStateException("Client exited before " + name + ". See " + fixture);
            }

            pause(name);
        }

        requireSignal(name);
    }

    private void requireSignal(String name) throws IOException {

        String value = Files.readString(fixture.resolve(name));
        if (!value.startsWith(invocation + "\n")) {
            throw new IllegalStateException("Invalid invocation in " + name);
        }
    }

    private void awaitExit(Process process, String side) throws Exception {

        while (process.isAlive()) {
            pause(side + " shutdown");
        }

        if (process.exitValue() != 0) {
            throw new IllegalStateException(side + " exited with " + process.exitValue() + ". See " + fixture);
        }
    }

    private void pause(String stage) throws InterruptedException {

        if (System.nanoTime() >= deadline) {
            throw new IllegalStateException("Timed out waiting for " + stage + ". See " + fixture);
        }

        Thread.sleep(100);
    }

    private synchronized void forceCleanup() {

        terminate(client);
        terminate(server);
    }

    private static void terminate(Process process) {

        if (process == null || !process.isAlive()) {
            return;
        }

        process.destroy();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                if (!process.waitFor(5, TimeUnit.SECONDS)) {
                    System.err.println("Test child didn't terminate: " + process.pid());
                }
            }
        }
        catch (InterruptedException exception) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }
}
