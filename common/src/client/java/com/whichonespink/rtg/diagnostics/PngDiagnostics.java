package com.whichonespink.rtg.diagnostics;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Embeds diagnostic JSON as an uncompressed UTF-8 text chunk in an existing PNG.
 *
 * <p>The original chunks are streamed into a temporary file without decoding pixels. Their checksums and
 * the file ending are checked before the new file replaces the screenshot atomically. If atomic replacement
 * isn't available, the original remains in place and the temporary file is removed.
 *
 * <p>Each call adds a chunk before IEND. It doesn't search for or replace earlier RTG metadata.
 */
public final class PngDiagnostics {

    public static final String KEY = "rtg:screenshot_data";
    private static final byte[] SIGNATURE = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};

    public static void embed(Path png, String json) throws IOException {

        byte[] keyword = KEY.getBytes(StandardCharsets.ISO_8859_1);
        byte[] text = json.getBytes(StandardCharsets.UTF_8);
        var payload = new ByteArrayOutputStream();
        payload.write(keyword);
        payload.write(new byte[5]);
        payload.write(text);
        Path temporary = Files.createTempFile(png.toAbsolutePath().getParent(), ".rtg-screenshot-", ".tmp");
        try {
            try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(png)));
                 var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary)))) {
                if (!Arrays.equals(in.readNBytes(8), SIGNATURE)) {
                    throw new IOException("Not a PNG");
                }

                out.write(SIGNATURE);
                byte[] buffer = new byte[65536];
                while (true) {
                    int length = in.readInt();
                    if (length < 0) {
                        throw new IOException("Invalid PNG chunk length");
                    }

                    byte[] type = in.readNBytes(4);
                    if (type.length != 4) {
                        throw new EOFException();
                    }

                    boolean end = Arrays.equals(type, new byte[]{73, 69, 78, 68});
                    if (end) {
                        if (length != 0) {
                            throw new IOException("Invalid IEND");
                        }

                        writeChunk(out, payload.toByteArray());
                    }

                    out.writeInt(length);
                    out.write(type);
                    CRC32 crc = new CRC32();
                    crc.update(type);
                    int remaining = length;
                    while (remaining > 0) {
                        int n = in.read(buffer, 0, Math.min(buffer.length, remaining));
                        if (n < 0) {
                            throw new EOFException();
                        }

                        out.write(buffer, 0, n);
                        crc.update(buffer, 0, n);
                        remaining -= n;
                    }

                    int checksum = in.readInt();
                    if (checksum != (int) crc.getValue()) {
                        throw new IOException("PNG checksum mismatch");
                    }

                    out.writeInt(checksum);
                    if (end) {
                        if (in.read() != -1) {
                            throw new IOException("Trailing PNG data");
                        }

                        break;
                    }
                }
            }

            // If atomic replacement is unavailable, leave the original screenshot intact.
            Files.move(temporary, png, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void writeChunk(DataOutputStream out, byte[] data) throws IOException {

        byte[] type = {105, 84, 88, 116};
        CRC32 crc = new CRC32();
        crc.update(type);
        crc.update(data);
        out.writeInt(data.length);
        out.write(type);
        out.write(data);
        out.writeInt((int) crc.getValue());
    }

    private PngDiagnostics() {

    }
}
