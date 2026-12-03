package com.whichonespink.rtg.workbench.preview;

import java.util.Arrays;

/**
 * Renders a sampled height grid as an orthographic terrain image.
 *
 * <p>A depth buffer resolves overlapping triangles and interpolated lighting makes slopes easier
 * to read. The camera controls orbit, pan and zoom. Rendering consumes existing heights, so
 * camera changes don't need another terrain sample or access to the world.</p>
 */
public final class TerrainMesh {

    public record Camera(double yaw, double pitch, double zoom, double panX, double panY) {

        public static Camera defaults() {

            return new Camera(-.65, .65, 1, 0, 0);
        }

        /**
         * Minecraft yaw zero faces +Z. the mesh camera looks along negative rotated Z.
         */
        public static Camera fromFacing(double yawDegrees, double pitchDegrees) {

            return new Camera(Math.PI - Math.toRadians(yawDegrees), Math.toRadians(Math.clamp(pitchDegrees, 15, 80)), 1, 0, 0);
        }

        public double compassX(double x, double z) {

            return x * Math.cos(yaw) - z * Math.sin(yaw);
        }

        public double compassY(double x, double z) {

            return x * Math.sin(yaw) + z * Math.cos(yaw);
        }

        public String heading() {

            double degrees = ((180 - Math.toDegrees(yaw)) % 360 + 360) % 360;
            return new String[]{"S", "SW", "W", "NW", "N", "NE", "E", "SE"}[(int) Math.round(degrees / 45) % 8];
        }

        public Camera orbit(double x, double y) {

            return new Camera(yaw + x * .012, Math.clamp(pitch + y * .01, .12, 1.48), zoom, panX, panY);
        }

        public Camera pan(double x, double y) {

            return new Camera(yaw, pitch, zoom, panX + x, panY + y);
        }

        public Camera zoom(double amount) {

            return new Camera(yaw, pitch, Math.clamp(zoom * Math.pow(1.15, amount), .3, 6), panX, panY);
        }
    }

    private record Vertex(double x, double y, double depth, double light) {

    }

    /**
     * ARGB pixels. resolution is bounded by the caller. Camera changes require no terrain resampling.
     */
    public static int[] render(int[] heights, int size, int span, int width, int height, Camera camera) {

        if (size < 2 || heights.length != size * size || span <= 0 || width < 1 || height < 1) {
            throw new IllegalArgumentException("Invalid terrain mesh");
        }

        int[] pixels = new int[width * height];
        Arrays.fill(pixels, 0xFF151D19);
        float[] depth = new float[pixels.length];
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        var vertices = new Vertex[heights.length];
        double step = span / (double) (size - 1), scale = Math.min(width, height * 1.65) * .72 / span * camera.zoom;
        double cy = Math.cos(camera.yaw), sy = Math.sin(camera.yaw), cp = Math.cos(camera.pitch), sp = Math.sin(camera.pitch);
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int i = z * size + x, xl = Math.max(0, x - 1), xr = Math.min(size - 1, x + 1), zl = Math.max(0, z - 1), zr = Math.min(size - 1, z + 1);
                double nx = -(heights[z * size + xr] - heights[z * size + xl]) / ((xr - xl) * step), nz = -(heights[zr * size + x] - heights[zl * size + x]) / ((zr - zl) * step);
                double light = .4 + .6 * Math.max(0, (nx * -.4 + .82 + nz * -.4) / Math.sqrt(nx * nx + 1 + nz * nz));
                double wx = x * step - span * .5, wz = z * step - span * .5, wy = heights[i] - 128;
                double rx = wx * cy - wz * sy, rz = wx * sy + wz * cy;
                vertices[i] = new Vertex(width * .5 + rx * scale + camera.panX * 2, height * .5 + (rz * sp - wy * cp) * scale + camera.panY * 2, rz * cp + wy * sp, light);
            }
        }

        for (int z = 0; z < size - 1; z++) {
            for (int x = 0; x < size - 1; x++) {
                int a = z * size + x, b = a + 1, c = a + size, d = c + 1;
                triangle(vertices[a], vertices[b], vertices[d], pixels, depth, width, height);
                triangle(vertices[a], vertices[d], vertices[c], pixels, depth, width, height);
            }
        }

        return pixels;
    }

    private static double edge(Vertex a, Vertex b, double x, double y) {

        return (x - a.x) * (b.y - a.y) - (y - a.y) * (b.x - a.x);
    }

    private static void triangle(Vertex a, Vertex b, Vertex c, int[] pixels, float[] depth, int width, int height) {

        double area = edge(a, b, c.x, c.y);
        if (Math.abs(area) < 1e-8) {
            return;
        }

        int left = Math.max(0, (int) Math.floor(Math.min(a.x, Math.min(b.x, c.x)))), right = Math.min(width - 1, (int) Math.ceil(Math.max(a.x, Math.max(b.x, c.x))));
        int top = Math.max(0, (int) Math.floor(Math.min(a.y, Math.min(b.y, c.y)))), bottom = Math.min(height - 1, (int) Math.ceil(Math.max(a.y, Math.max(b.y, c.y))));
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                double wa = edge(b, c, x + .5, y + .5) / area, wb = edge(c, a, x + .5, y + .5) / area, wc = 1 - wa - wb;
                if (wa < -.00001 || wb < -.00001 || wc < -.00001) {
                    continue;
                }

                float d = (float) (wa * a.depth + wb * b.depth + wc * c.depth);
                int index = y * width + x;
                if (d <= depth[index]) {
                    continue;
                }

                depth[index] = d;
                double light = Math.clamp(wa * a.light + wb * b.light + wc * c.light, 0, 1);
                pixels[index] = 0xFF000000 | ((int) (174 * light) << 16) | ((int) (183 * light) << 8) | (int) (156 * light);
            }
        }
    }
}
