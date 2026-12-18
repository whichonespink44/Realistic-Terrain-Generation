package com.whichonespink.rtg.decoration.region;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import javax.imageio.ImageIO;

import com.whichonespink.rtg.region.BiomeRegions;
import com.whichonespink.rtg.region.RegionGeometry;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.test.CheckReport;

public final class BiomeRegionsTest {

    private static final long SEED = 4229393607241102979L;
    private static final List<RegionVariant> TWO = List.of(new RegionVariant("rtg:tall", 70),
        new RegionVariant("rtg:short", 30));

    public static void main(String[] args) throws Exception {

        Path output = Path.of(args[0]);
        var report = new CheckReport("Regional biome", output.resolve("index.html"),
            output.resolve("TEST-regions.xml"), List.of("Validation", "Distribution and independent patterns",
            "Pure cores", "Bounded neighbour search", "Continuity and coordinate scaling",
            "Boundary crossings and junctions", "Concurrent repeatability", "Two and ten variant diagnostics",
            "Recipe compatibility", "Regional settings persistence", "Legacy execution parity",
            "Weighted candidate density", "Local pruning and shared anchors"));
        try {
            report.start("Validation");
            validation();
            RegionalSurfacesTest.verify();
            report.passed();
            report.start("Distribution and independent patterns");
            distribution();
            report.passed();
            report.start("Pure cores");
            cores();
            report.passed();
            report.start("Bounded neighbour search");
            search();
            report.passed();
            report.start("Continuity and coordinate scaling");
            continuity();
            report.passed();
            report.start("Boundary crossings and junctions");
            boundaries();
            report.passed();
            report.start("Concurrent repeatability");
            concurrency();
            report.passed();
            report.start("Two and ten variant diagnostics");
            diagnostics(output, TWO, "two");
            diagnostics(output, ten(), "ten");
            report.passed();
            report.start("Recipe compatibility");
            RegionalDataTest.recipes();
            report.passed();
            report.start("Regional settings persistence");
            RegionalDataTest.settings(output);
            report.passed();
            report.start("Legacy execution parity");
            RegionalExecutionTest.legacy();
            report.passed();
            report.start("Weighted candidate density");
            RegionalExecutionTest.thinning();
            report.passed();
            report.start("Local pruning and shared anchors");
            RegionalExecutionTest.locality();
            report.passed();
            report.complete();
        }
        catch (Throwable exception) {
            report.failed(exception);
            throw exception;
        }
    }

    private static BiomeRegions field(long seed, String biome, double size, double blending,
                                      List<RegionVariant> variants) {

        return new BiomeRegions(seed, biome, new RegionGeometry(size, blending), variants);
    }

    private static void validation() {

        int rejected = 0;
        for (int example = 0; example < 12; example++) {
            try {
                switch (example) {
                    case 0 -> new RegionGeometry(Double.NaN, 0.1);
                    case 1 -> new RegionGeometry(1000, Double.NaN);
                    case 2 -> new RegionGeometry(1000, 0.401);
                    case 3 -> new RegionGeometry(0, 0);
                    case 4 -> new RegionVariant("rtg:bad", -1);
                    case 5 -> new RegionVariant("bad id", 1);
                    case 6 -> new RegionVariant("rtg:bad", Double.POSITIVE_INFINITY);
                    case 7 -> field(SEED, "minecraft:forest", 1024, 0.2, List.of());
                    case 8 -> field(SEED, "minecraft:forest", 1024, 0.2,
                        List.of(new RegionVariant("rtg:zero", 0)));
                    case 9 -> field(SEED, "minecraft:forest", 1024, 0.2, List.of(TWO.getFirst(), TWO.getFirst()));
                    case 10 -> field(SEED, "minecraft:forest", 1024, 0.2, TWO).sample(Double.NaN, 0);
                    case 11 -> field(SEED, "minecraft:forest", 1024, 0.2, TWO).sample(30_000_001, 0);
                    default -> throw new AssertionError("Unknown validation example");
                }
            }
            catch (IllegalArgumentException expected) {
                rejected++;
            }
        }

        require(rejected == 12, "Invalid input was accepted");
        var zero = field(SEED, "minecraft:forest", 1024, 0.4,
            List.of(new RegionVariant("rtg:zero", 0), new RegionVariant("rtg:only", 1)));
        for (int i = -50; i < 50; i++) {
            require(zero.sample(i * 177.3, i * -253.4).weights().equals(Map.of("rtg:only", 1.0)),
                "Zero weight or single variant changed output");
        }
    }

    private static void distribution() {

        var field = field(SEED, "minecraft:forest", 1024, 0.2, TWO);
        var reversed = field(SEED, "minecraft:forest", 1024, 0.2, List.of(TWO.get(1), TWO.get(0)));
        var proportional = field(SEED, "minecraft:forest", 1024, 0.2,
            List.of(new RegionVariant("rtg:tall", 7), new RegionVariant("rtg:short", 3)));
        var birch = field(SEED, "minecraft:birch_forest", 1024, 0.2, TWO);
        var otherSeed = field(SEED + 1, "minecraft:forest", 1024, 0.2, TWO);
        var ten = field(SEED, "minecraft:forest", 1024, 0.2, ten());
        int tall = 0;
        int different = 0;
        var counts = new HashMap<String, Integer>();
        for (int x = -128; x < 128; x++) {
            for (int z = -128; z < 128; z++) {
                var site = field.site(x, z);
                require(site.equals(reversed.site(x, z)), "List order changed identity");
                require(site.equals(proportional.site(x, z)), "Proportional weights changed identity");
                require(site.key() != birch.site(x, z).key(), "Biome fields share identity");
                require(site.key() != otherSeed.site(x, z).key(), "World seeds share identity");
                if (site.variant().equals("rtg:tall")) {
                    tall++;
                }

                if (!site.variant().equals(birch.site(x, z).variant())) {
                    different++;
                }

                String id = ten.site(x, z).variant();
                counts.put(id, counts.getOrDefault(id, 0) + 1);
            }
        }

        require(Math.abs(tall / 65536.0 - 0.7) < 0.015, "70/30 assignment distribution");
        require(different > 20000, "Biome patterns are correlated");
        require(counts.size() == 10, "Some variants were never assigned");
        for (int count : counts.values()) {
            require(Math.abs(count / 65536.0 - 0.1) < 0.01, "Ten-variant distribution");
        }
    }

    private static void cores() {

        for (long seed : new long[]{SEED, -1, 0, Long.MIN_VALUE}) {
            var field = field(seed, "minecraft:forest", 1024, RegionGeometry.MAX_BLENDING, ten());
            double radius = field.geometry().guaranteedCoreRadius() * 0.999;
            require(radius > 100, "Core radius collapsed");
            for (int x = -8; x <= 8; x++) {
                for (int z = -8; z <= 8; z++) {
                    var site = field.site(x, z);
                    for (int angle = 0; angle < 16; angle++) {
                        double a = angle * Math.PI / 8;
                        var sample = field.sample(site.x() + Math.cos(a) * radius,
                            site.z() + Math.sin(a) * radius);
                        require(sample.regionKey() == site.key(), "Core belongs to another site");
                        require(sample.weights().equals(Map.of(site.variant(), 1.0)), "Core was mixed");
                    }
                }
            }
        }
    }

    private static void search() {

        var field = field(SEED, "minecraft:forest", 1024, 0.4, ten());
        var random = new Random(1234);
        for (int i = 0; i < 1500; i++) {
            double x = (random.nextDouble() - 0.5) * 60000;
            double z = (random.nextDouble() - 0.5) * 60000;
            var sites = new ArrayList<BiomeRegions.Site>();
            double nearest = Double.POSITIVE_INFINITY;
            BiomeRegions.Site chosen = null;
            int cx = (int) Math.floor(x / 1024);
            int cz = (int) Math.floor(z / 1024);
            for (int dx = -5; dx <= 5; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    var site = field.site(cx + dx, cz + dz);
                    sites.add(site);
                    double distance = Math.hypot(x - site.x(), z - site.z());
                    if (distance < nearest) {
                        nearest = distance;
                        chosen = site;
                    }
                }
            }

            var weights = new LinkedHashMap<String, Double>();
            double sum = 0;
            for (var site : sites) {
                double t = (Math.hypot(x - site.x(), z - site.z()) - nearest) / (1024 * 0.4);
                if (t >= 1) {
                    continue;
                }

                double value = 1 - t * t * (3 - 2 * t);
                weights.put(site.variant(), weights.getOrDefault(site.variant(), 0.0) + value);
                sum += value;
            }

            var actual = field.sample(x, z);
            require(chosen != null && chosen.key() == actual.regionKey(), "Nearest site omitted");
            for (var variant : ten()) {
                close(actual.weight(variant.id()), weights.getOrDefault(variant.id(), 0.0) / sum, 1e-12,
                    "Search omitted a contributing neighbour");
            }
        }
    }

    private static void continuity() {

        var field = field(SEED, "minecraft:forest", 1024, 0.4, ten());
        var scaled = field(SEED, "minecraft:forest", 2048, 0.4, ten());
        var random = new Random(987);
        for (int i = 0; i < 10000; i++) {
            double x = (random.nextDouble() - 0.5) * 30000;
            double z = (random.nextDouble() - 0.5) * 30000;
            if (i % 2 == 0) {
                x = Math.floor(x / 1024) * 1024;
            }

            var centre = field.sample(x, z);
            var left = field.sample(x - 0.001, z - 0.001);
            var right = field.sample(x + 0.001, z + 0.001);
            var twice = scaled.sample(x * 2, z * 2);
            double sum = 0;
            for (var variant : ten()) {
                double value = centre.weight(variant.id());
                require(Double.isFinite(value) && value >= 0 && value <= 1, "Invalid mixture");
                sum += value;
                close(left.weight(variant.id()), right.weight(variant.id()), 0.0001, "Discontinuous mixture");
                close(value, twice.weight(variant.id()), 1e-12, "Scale changed pattern");
            }

            close(sum, 1, 1e-12, "Weights not normalised");
            require(centre.regionKey() == twice.regionKey(), "Scale changed region identity");
        }
    }

    private static void boundaries() {

        var field = field(SEED, "minecraft:forest", 1024, 0.4, ten());
        int crossings = 0;
        int junctions = 0;
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) {
                var a = field.site(x, z);
                var b = field.site(x + 1, z);
                if (a.variant().equals(b.variant())) {
                    continue;
                }

                double mx = (a.x() + b.x()) / 2;
                double mz = (a.z() + b.z()) / 2;
                var mid = field.sample(mx, mz);
                if (mid.regionKey() != a.key() && mid.regionKey() != b.key()) {
                    continue;
                }

                double dx = (b.x() - a.x()) * 1e-7;
                double dz = (b.z() - a.z()) * 1e-7;
                var left = field.sample(mx - dx, mz - dz);
                var right = field.sample(mx + dx, mz + dz);
                require(left.regionKey() == a.key() && right.regionKey() == b.key(), "Boundary ownership");
                require(mid.weight(a.variant()) > 0 && mid.weight(b.variant()) > 0, "Boundary did not mix");
                if (mid.weights().size() > 2) {
                    junctions++;
                }

                for (var variant : ten()) {
                    close(left.weight(variant.id()), right.weight(variant.id()), 1e-5,
                        "Variant weights jumped across an ownership boundary");
                }

                crossings++;
            }
        }

        require(crossings > 300, "Too few actual boundaries tested");
        require(junctions > 0, "No multi-variant junctions tested");
    }

    private static void concurrency() throws Exception {

        var field = field(SEED, "minecraft:forest", 1024, 0.4, ten());
        var work = new SampleTask(field);
        List<BiomeRegions.Sample> expected = work.call();
        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks = new ArrayList<SampleTask>();
            for (int i = 0; i < 8; i++) {
                tasks.add(new SampleTask(field));
            }

            for (var future : pool.invokeAll(tasks)) {
                require(expected.equals(future.get()), "Thread scheduling changed samples");
            }
        }
    }

    private static void diagnostics(Path output, List<RegionVariant> variants, String name) throws Exception {

        var field = field(SEED, "minecraft:forest", 1024, 0.2, variants);
        BufferedImage image = new BufferedImage(384, 384, BufferedImage.TYPE_INT_RGB);
        int pure = 0;
        long start = System.nanoTime();
        for (int z = 0; z < image.getHeight(); z++) {
            for (int x = 0; x < image.getWidth(); x++) {
                var sample = field.sample((x - 192) * 32, (z - 192) * 32);
                if (sample.weights().size() == 1) {
                    pure++;
                }

                double red = 0;
                double green = 0;
                double blue = 0;
                for (int i = 0; i < variants.size(); i++) {
                    Color colour = Color.getHSBColor(i / (float) variants.size(), 0.65f, 0.9f);
                    double weight = sample.weight(variants.get(i).id());
                    red += colour.getRed() * weight;
                    green += colour.getGreen() * weight;
                    blue += colour.getBlue() * weight;
                }

                image.setRGB(x, z, new Color((int) red, (int) green, (int) blue).getRGB());
            }
        }

        ImageIO.write(image, "png", output.resolve(name + "-regions.png").toFile());
        Files.writeString(output.resolve(name + "-regions.txt"), "Seed: " + SEED
            + "\nRegion spacing: 1024 blocks; blending: 0.2; image: 12288 blocks square"
            + "\nPure samples: " + pure + "/147456\nVariants: " + variants
            + "\nDiagnostic rendering milliseconds: " + (System.nanoTime() - start) / 1_000_000
            + "\nThis is a synthetic field, not a biome map or gameplay benchmark.\n");
        require(pure > 147456 / 2, "Diagnostic field has too little unmixed territory");
    }

    private static List<RegionVariant> ten() {

        var variants = new ArrayList<RegionVariant>();
        for (int i = 0; i < 10; i++) {
            variants.add(new RegionVariant("rtg:variant_" + i, 1));
        }

        return List.copyOf(variants);
    }

    private static void close(double actual, double expected, double tolerance, String message) {

        require(Math.abs(actual - expected) <= tolerance, message + ": " + actual + " != " + expected);
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private record SampleTask(BiomeRegions field) implements Callable<List<BiomeRegions.Sample>> {

        @Override
        public List<BiomeRegions.Sample> call() {

            var result = new ArrayList<BiomeRegions.Sample>();
            for (int i = 0; i < 1000; i++) {
                result.add(field.sample(i * -173.25, i * 219.75));
            }

            return result;
        }
    }
}
