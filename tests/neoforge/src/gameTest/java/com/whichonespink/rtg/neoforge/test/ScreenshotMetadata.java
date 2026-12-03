package com.whichonespink.rtg.neoforge.test;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.diagnostics.PngDiagnostics;

/**
 * Checks complete PNG chunks and decodes the uncompressed RTG diagnostic JSON used by screenshot tests.
 */
final class ScreenshotMetadata {

    static JsonObject read(Path path) throws IOException {

        JsonObject metadata = null;
        try (var input = new DataInputStream(Files.newInputStream(path))) {
            if (input.readLong() != 0x89504e470d0a1a0aL) {
                throw new IOException("Invalid PNG signature");
            }

            while (true) {
                int length = input.readInt();
                if (length < 0 || length > 64 * 1024 * 1024) {
                    throw new IOException("Invalid PNG chunk size");
                }

                byte[] type = input.readNBytes(4);
                byte[] data = input.readNBytes(length);
                if (type.length != 4 || data.length != length) {
                    throw new IOException("Incomplete PNG chunk");
                }

                CRC32 crc = new CRC32();
                crc.update(type);
                crc.update(data);
                if ((int) crc.getValue() != input.readInt()) {
                    throw new IOException("PNG checksum mismatch");
                }

                String name = new String(type, StandardCharsets.US_ASCII);
                byte[] prefix = (PngDiagnostics.KEY + "\0\0\0\0\0").getBytes(StandardCharsets.ISO_8859_1);
                byte[] keyword = (PngDiagnostics.KEY + "\0").getBytes(StandardCharsets.ISO_8859_1);
                if (name.equals("iTXt") && data.length >= keyword.length
                    && Arrays.equals(keyword, Arrays.copyOf(data, keyword.length))) {
                    if (data.length < prefix.length || !Arrays.equals(prefix, Arrays.copyOf(data, prefix.length))) {
                        throw new IOException("Unsupported RTG metadata encoding");
                    }

                    if (metadata != null) {
                        throw new IOException("Duplicate RTG screenshot metadata");
                    }

                    metadata = JsonParser.parseString(new String(data, prefix.length, data.length - prefix.length,
                        StandardCharsets.UTF_8)).getAsJsonObject();
                }

                if (name.equals("IEND")) {
                    if (length != 0 || input.read() != -1) {
                        throw new IOException("Invalid PNG ending");
                    }

                    if (ImageIO.read(path.toFile()) == null) {
                        throw new IOException("PNG image couldn't be decoded");
                    }

                    return metadata;
                }
            }
        }
    }

    private ScreenshotMetadata() {

    }
}
