package com.elfmcys.yesstevemodel.gpu;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.TreeSet;

final class PieMesh {
    static final float TAU = (float) (Math.PI * 2.0);
    private static final int FEATHER_STEPS = 4;
    private static final double MAX_CHORD_ERROR = 0.1;

    private record Slice(float x, float y, float inner, float outer, float start, float end, int color, float feather) {}

    // Slots repeat between frames. Cache only immutable vertex data, never GUI poses or scissors.
    private static final LinkedHashMap<Slice, List<Vertex>> CACHE = new LinkedHashMap<>(64, 0.75f, true);

    private PieMesh() {
    }

    static List<Vertex> build(float centerX, float centerY, float innerRadius, float outerRadius,
                              float startAngle, float endAngle, int color, float feather) {
        Slice key = new Slice(centerX, centerY, innerRadius, outerRadius, startAngle, endAngle, color, feather);
        synchronized (CACHE) {
            List<Vertex> existing = CACHE.get(key);
            if (existing != null) return existing;
        }
        var mesh = tessellate(centerX, centerY, innerRadius, outerRadius, startAngle, endAngle, color, feather);
        if (!mesh.isEmpty() && mesh.size() <= 4096) {
            synchronized (CACHE) {
                CACHE.put(key, mesh);
                if (CACHE.size() > 64) CACHE.pollFirstEntry();
            }
        }
        return mesh;
    }

    private static List<Vertex> tessellate(float centerX, float centerY, float innerRadius, float outerRadius,
                                           float startAngle, float endAngle, int color, float feather) {
        double span = (double) endAngle - startAngle;
        if (outerRadius <= 0 || span <= 0 || (color >>> 24) == 0) {
            return List.of();
        }
        double inner = Math.max(0, innerRadius);
        double smooth = Math.max(0, feather);
        double firstRadius = inner == 0 ? 0 : Math.max(0, inner - smooth);
        if (firstRadius >= outerRadius) {
            return List.of();
        }

        boolean fullCircle = span >= TAU - 1.0e-4;
        span = fullCircle ? Math.PI * 2.0 : span;
        double start = startAngle % (Math.PI * 2.0);
        double angleStep = Math.min(Math.PI / 16.0,
                2.0 * Math.acos(Math.max(-1.0, 1.0 - MAX_CHORD_ERROR / outerRadius)));
        int arcSteps = Math.max(1, (int) Math.ceil(span / angleStep));
        var radii = new TreeSet<Double>();
        radii.add(firstRadius);
        radii.add((double) outerRadius);
        for (int i = 0; i <= FEATHER_STEPS; i++) {
            addRadius(radii, inner - smooth + smooth * i / FEATHER_STEPS, firstRadius, outerRadius);
            addRadius(radii, outerRadius - smooth + smooth * i / FEATHER_STEPS, firstRadius, outerRadius);
        }
        if (!fullCircle && smooth > 0) {
            // Angular feather width varies with radius. Keep its curved boundary locally linear.
            addRadius(radii, 1.0, firstRadius, outerRadius);
            int steps = Math.max(1, (int) Math.ceil((outerRadius - firstRadius) / 4.0));
            for (int i = 1; i < steps; i++) {
                radii.add(firstRadius + (outerRadius - firstRadius) * i / steps);
            }
        }

        var vertices = new ArrayList<Vertex>();
        Vertex[] previous = null;
        for (double radius : radii) {
            Vertex[] ring = ring(centerX, centerY, radius, inner, outerRadius, start, span,
                    smooth, color, fullCircle, arcSteps);
            if (previous != null) {
                for (int i = 0; i < ring.length - 1; i++) {
                    // GUI uses quads; the innermost disk cells naturally become triangles.
                    vertices.add(previous[i]);
                    vertices.add(previous[i + 1]);
                    vertices.add(ring[i + 1]);
                    vertices.add(ring[i]);
                }
            }
            previous = ring;
        }
        return List.copyOf(vertices);
    }

    private static void addRadius(TreeSet<Double> radii, double radius, double first, double last) {
        if (radius > first && radius < last) {
            radii.add(radius);
        }
    }

    private static Vertex[] ring(float centerX, float centerY, double radius, double inner,
                                 double outer, double start, double span, double feather, int color,
                                 boolean fullCircle, int arcSteps) {
        int edgeSteps = !fullCircle && feather > 0 ? FEATHER_STEPS : 0;
        var vertices = new Vertex[arcSteps + 2 * edgeSteps + 1];
        double edge = edgeSteps == 0 ? 0 : Math.min(span / 2.0, feather / Math.max(radius, 1.0));
        for (int i = 0; i < vertices.length; i++) {
            double angle;
            if (i < edgeSteps) {
                angle = edge * i / edgeSteps;
            } else if (i <= edgeSteps + arcSteps) {
                angle = edge + (span - 2.0 * edge) * (i - edgeSteps) / arcSteps;
            } else {
                angle = span - edge + edge * (i - edgeSteps - arcSteps) / edgeSteps;
            }
            double mask = coverage(radius, angle, inner, outer, span, feather, fullCircle);
            int alpha = (int) Math.round((color >>> 24) * mask);
            double absoluteAngle = start + angle;
            vertices[i] = new Vertex((float) (centerX + radius * Math.cos(absoluteAngle)),
                    (float) (centerY + radius * Math.sin(absoluteAngle)),
                    (color & 0x00FFFFFF) | (alpha << 24));
        }
        if (fullCircle) {
            vertices[vertices.length - 1] = vertices[0];
        }
        return vertices;
    }

    static double coverage(double radius, double angle, double inner, double outer,
                           double span, double feather, boolean fullCircle) {
        if (feather <= 0) {
            return radius >= inner && radius <= outer ? 1.0 : 0.0;
        }
        double mask = 1.0 - smoothstep(outer - feather, outer, radius);
        if (inner > 0) {
            mask *= smoothstep(inner - feather, inner, radius);
        }
        if (!fullCircle) {
            double angularFeather = feather / Math.max(radius, 1.0);
            mask *= smoothstep(0, angularFeather, angle)
                    * (1.0 - smoothstep(span - angularFeather, span, angle));
        }
        return mask;
    }

    private static double smoothstep(double low, double high, double value) {
        double t = Math.max(0.0, Math.min(1.0, (value - low) / (high - low)));
        return t * t * (3.0 - 2.0 * t);
    }

    record Vertex(float x, float y, int color) {
    }
}
