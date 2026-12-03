package com.whichonespink.rtg.workbench.nursery;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.NativeImage;
import org.joml.Vector3fc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.workbench.ui.mixin.TreeSpriteAccessor;

/**
 * Fixed-camera software thumbnail using the client's baked block models and loaded textures.
 */
public final class TreeSpecimenImage {

    private record Vertex(double x, double y, double depth, double u, double v) {

    }

    private record Face(Vertex[] vertices, Pixels texture, int tint, double light, double depth) {

    }

    private record Pixels(int width, int height, int[] colours) {

    }

    public static final class Preparation {

        private final TreeSpecimenCapture.Snapshot snapshot;
        private final Iterator<Map.Entry<BlockPos, BlockState>> entries;
        private final List<Face> faces = new ArrayList<>();
        private final Map<TextureAtlasSprite, Pixels> textures = new IdentityHashMap<>();

        public Preparation(TreeSpecimenCapture.Snapshot snapshot) {

            this.snapshot = snapshot;
            entries = snapshot.blocks().entrySet().iterator();
        }

        public boolean step(Minecraft client) {

            long deadline = System.nanoTime() + 3_000_000;
            int count = 0;
            while (entries.hasNext() && count++ < 128) {
                append(client, entries.next());
                if (System.nanoTime() >= deadline) {
                    break;
                }
            }

            return !entries.hasNext();
        }

        private Pixels pixels(TextureAtlasSprite sprite) {

            Pixels known = textures.get(sprite);
            if (known != null) {
                return known;
            }

            NativeImage source = ((TreeSpriteAccessor) sprite.contents()).rtg$originalImage();
            int w = sprite.contents().width();
            int h = sprite.contents().height();
            int[] colours = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    colours[y * w + x] = source.getPixel(x, y);
                }
            }

            Pixels result = new Pixels(w, h, colours);
            textures.put(sprite, result);
            return result;
        }

        private void append(Minecraft client, Map.Entry<BlockPos, BlockState> entry) {

            BlockPos pos = entry.getKey();
            BlockState state = entry.getValue();
            List<BlockStateModelPart> parts = new ArrayList<>();
            client.getModelManager().getBlockStateModelSet().get(state).collectParts(
                RandomSource.create(state.getSeed(pos)), parts);
            for (BlockStateModelPart part : parts) {
                List<BakedQuad> quads = new ArrayList<>(part.getQuads(null));
                for (Direction direction : Direction.values()) {
                    BlockState neighbour = snapshot.blocks().get(pos.relative(direction));
                    if (neighbour == null || !neighbour.canOcclude()) {
                        quads.addAll(part.getQuads(direction));
                    }
                }

                for (BakedQuad quad : quads) {
                    TextureAtlasSprite sprite = quad.materialInfo().sprite();
                    Vertex[] vertices = new Vertex[4];
                    for (int i = 0; i < 4; i++) {
                        Vector3fc v = quad.position(i);
                        double x = pos.getX() + v.x();
                        double y = pos.getY() + v.y();
                        double z = pos.getZ() + v.z();
                        double u = (UVPair.unpackU(quad.packedUV(i)) - sprite.getU0()) /
                            (sprite.getU1() - sprite.getU0());
                        double t = (UVPair.unpackV(quad.packedUV(i)) - sprite.getV0()) /
                            (sprite.getV1() - sprite.getV0());
                        vertices[i] = new Vertex(x, y, z, u, t);
                    }

                    int tint = -1;
                    if (quad.materialInfo().isTinted()) {
                        var source = client.getBlockColors().getTintSource(state, quad.materialInfo().tintIndex());
                        if (source != null) {
                            tint = source.color(state);
                        }
                    }

                    double light = switch (quad.direction()) {
                        case UP -> 1;
                        case DOWN -> .55;
                        case NORTH, SOUTH -> .85;
                        case EAST, WEST -> .70;
                    };
                    faces.add(new Face(vertices, pixels(sprite), tint, light, 0));
                }
            }
        }

        public Prepared finish() {

            if (entries.hasNext()) {
                throw new IllegalStateException("Tree model preparation is incomplete");
            }

            return new Prepared(List.copyOf(faces));
        }
    }

    public static final class Prepared {

        private final List<Face> faces;

        private Prepared(List<Face> faces) {

            this.faces = faces;
        }

        public int[] rasterise(int size) {

            return rasterise(size, Math.PI / 4, Math.asin(.4), 1, 0, 0);
        }

        public int[] rasterise(int size, double yaw, double pitch, double zoom, double panX, double panY) {

            if (faces.isEmpty()) {
                throw new IllegalStateException("No block models in specimen");
            }

            double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
            double cos = Math.cos(yaw), sin = Math.sin(yaw);
            double tilt = Math.sin(pitch), rise = Math.cos(pitch);
            List<Face> ordered = new ArrayList<>();
            for (Face face : faces) {
                Vertex[] vertices = new Vertex[4];
                double depth = 0;
                for (int i = 0; i < 4; i++) {
                    Vertex v = face.vertices()[i];
                    double x = v.x() * cos - v.depth() * sin;
                    double forward = v.x() * sin + v.depth() * cos;
                    double y = forward * tilt - v.y() * rise;
                    double z = forward * rise + v.y() * tilt;
                    vertices[i] = new Vertex(x, y, z, v.u(), v.v());
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                    depth += z;
                }

                ordered.add(new Face(vertices, face.texture(), face.tint(), face.light(), depth / 4));
            }

            double scale = (size - 24) / Math.max(maxX - minX, maxY - minY) * zoom;
            double cx = (minX + maxX) / 2;
            double cy = (minY + maxY) / 2;
            int[] pixels = new int[size * size];
            Arrays.fill(pixels, 0xFF202720);
            float[] depths = new float[pixels.length];
            Arrays.fill(depths, Float.NEGATIVE_INFINITY);
            ordered.sort(Comparator.comparingDouble(Face::depth));
            for (Face face : ordered) {
                Vertex[] projected = new Vertex[4];
                for (int i = 0; i < 4; i++) {
                    Vertex v = face.vertices()[i];
                    projected[i] = new Vertex(size / 2.0 + panX * size + (v.x() - cx) * scale,
                        size / 2.0 + panY * size + (v.y() - cy) * scale, v.depth(), v.u(), v.v());
                }

                triangle(projected[0], projected[1], projected[2], face, pixels, depths, size);
                triangle(projected[0], projected[2], projected[3], face, pixels, depths, size);
            }

            return pixels;
        }
    }

    public static NativeImage render(Minecraft client, TreeSpecimenCapture.Snapshot snapshot, int size) {

        Preparation preparation = new Preparation(snapshot);
        while (!preparation.step(client)) {
            // Synchronous entry point for the diagnostic fixture only.
        }

        return image(preparation.finish().rasterise(size), size);
    }

    public static NativeImage image(int[] pixels, int size) {

        NativeImage image = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                image.setPixel(x, y, pixels[y * size + x]);
            }
        }

        return image;
    }

    private static double edge(Vertex a, Vertex b, double x, double y) {

        return (x - a.x()) * (b.y() - a.y()) - (y - a.y()) * (b.x() - a.x());
    }

    private static void triangle(Vertex a, Vertex b, Vertex c, Face face, int[] pixels, float[] depths, int size) {

        double area = edge(a, b, c.x(), c.y());
        if (Math.abs(area) < 1e-8) {
            return;
        }

        int left = Math.max(0, (int) Math.floor(Math.min(a.x(), Math.min(b.x(), c.x()))));
        int right = Math.min(size - 1, (int) Math.ceil(Math.max(a.x(), Math.max(b.x(), c.x()))));
        int top = Math.max(0, (int) Math.floor(Math.min(a.y(), Math.min(b.y(), c.y()))));
        int bottom = Math.min(size - 1, (int) Math.ceil(Math.max(a.y(), Math.max(b.y(), c.y()))));
        Pixels texture = face.texture();
        int tw = texture.width();
        int th = texture.height();
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                double wa = edge(b, c, x + .5, y + .5) / area;
                double wb = edge(c, a, x + .5, y + .5) / area;
                double wc = 1 - wa - wb;
                if (wa < 0 || wb < 0 || wc < 0) {
                    continue;
                }

                int index = y * size + x;
                float depth = (float) (wa * a.depth() + wb * b.depth() + wc * c.depth());
                if (depth <= depths[index]) {
                    continue;
                }

                int u = Math.clamp((int) ((wa * a.u() + wb * b.u() + wc * c.u()) * tw), 0, tw - 1);
                int v = Math.clamp((int) ((wa * a.v() + wb * b.v() + wc * c.v()) * th), 0, th - 1);
                int colour = texture.colours()[v * tw + u];
                int alpha = colour >>> 24;
                if (alpha < 16) {
                    continue;
                }

                int background = pixels[index];
                int result = 0xFF000000;
                for (int shift = 0; shift <= 16; shift += 8) {
                    double channel = ((colour >> shift) & 255) * ((face.tint() >> shift) & 255) / 255.0;
                    int lit = (int) (channel * face.light());
                    result |= ((lit * alpha + ((background >> shift) & 255) * (255 - alpha)) / 255) << shift;
                }

                pixels[index] = result;
                depths[index] = depth;
            }
        }
    }

    private TreeSpecimenImage() {

    }
}
