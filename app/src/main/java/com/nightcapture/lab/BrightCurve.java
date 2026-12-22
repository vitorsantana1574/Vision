package com.nightcapture.lab;

/**
 * "Clarear" tone curve, applied by the camera chip itself (Camera2
 * TONEMAP_MODE_CONTRAST_CURVE), so it costs nothing per frame. Shadows get a
 * gain that fades out towards white, so highlights are not burnt. Pure Java.
 */
final class BrightCurve {
    private BrightCurve() { }

    static float gain(int level) { return level >= 2 ? 3.5f : level == 1 ? 2.0f : 1f; }

    static float srgb(float x) {
        return x <= 0.0031308f ? 12.92f * x : (float) (1.055 * Math.pow(x, 1 / 2.4) - 0.055);
    }

    /** Linear input 0..1 -> output 0..1. */
    static float map(float x, float g) {
        float y = g * x / (1f + (g - 1f) * x);
        return Math.max(0f, Math.min(1f, srgb(y)));
    }

    /** Interleaved (in, out) pairs, denser in the shadows. */
    static float[] points(int level, int maxPoints) {
        int n = Math.max(2, Math.min(64, maxPoints));
        float g = gain(level);
        float[] p = new float[n * 2];
        for (int i = 0; i < n; i++) {
            float t = i / (float) (n - 1);
            float x = t * t;
            p[2 * i] = x;
            p[2 * i + 1] = map(x, g);
        }
        return p;
    }
}
