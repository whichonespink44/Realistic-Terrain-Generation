package com.whichonespink.rtg.neoforge.test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import javax.imageio.ImageIO;

import com.whichonespink.rtg.diagnostics.PngDiagnostics;

/**
 * Checks screenshot parsing against complete, truncated and corrupt PNG files without starting Minecraft.
 */
public final class ScreenshotMetadataTest {

    public static void main(String[] args) throws Exception {

        Path directory = Files.createTempDirectory(Path.of(args[0]), "png-");
        Path plain = directory.resolve("plain.png");
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", plain.toFile());
        if (ScreenshotMetadata.read(plain) != null) {
            throw new AssertionError("Plain image has metadata");
        }

        Path tagged = directory.resolve("tagged.png");
        Files.copy(plain, tagged);
        PngDiagnostics.embed(tagged, "{\"seed\":\"1234567\",\"camera\":{},\"applied_settings\":{}}");
        if (ScreenshotMetadata.read(tagged).get("seed").getAsLong() != 1234567) {
            throw new AssertionError("Metadata didn't round-trip");
        }

        byte[] bytes = Files.readAllBytes(tagged);
        Path broken = directory.resolve("broken.png");
        Files.write(broken, Arrays.copyOf(bytes, bytes.length - 4));
        rejected(broken);
        byte[] corrupt = bytes.clone();
        corrupt[20] ^= 1;
        Files.write(broken, corrupt);
        rejected(broken);
        Files.write(broken, Arrays.copyOf(bytes, bytes.length + 1));
        rejected(broken);
        PngDiagnostics.embed(tagged, "{}");
        rejected(tagged);
        Path malformed = directory.resolve("malformed.png");
        Files.copy(plain, malformed);
        PngDiagnostics.embed(malformed, "{broken");
        rejected(malformed);
        System.out.println("Screenshot metadata checks passed: plain, tagged, truncated, checksum, trailing, duplicate, JSON");
    }

    private static void rejected(Path path) throws Exception {

        try {
            ScreenshotMetadata.read(path);
        }
        catch (IOException | RuntimeException expected) {
            return;
        }

        throw new AssertionError("Invalid screenshot accepted: " + path);
    }

    private ScreenshotMetadataTest() {

    }
}
