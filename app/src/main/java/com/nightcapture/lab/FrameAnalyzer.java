package com.nightcapture.lab;

/**
 * CPU side of the night pipeline. Works on a small, already box-filtered luma
 * image read back from the GPU (about 1/8 of the video size) and returns:
 * brightness statistics, a global shift between consecutive frames (used to
 * align the temporal denoiser while the phone moves) and a smoothed digital
 * gain. Pure Java so it can be unit tested without a device.
 *
 * Arrays use GL order: row 0 is the bottom of the image, so a shift in pixels
 * maps directly to texture coordinates (du = dx / width, dv = dy / height).
 */
final class FrameAnalyzer {
    /** Gamma-space luma (0..1) below which the scene is treated as having no usable signal. */
    static final float NO_SIGNAL_GAMMA = 0.025f;
    /** Gamma-space luma below which the scene is "low light". */
    static final float LOW_LIGHT_GAMMA = 0.15f;
    static final int LIGHT_OK = 0, LIGHT_LOW = 1, LIGHT_NONE = 2;

    static final class Stats {
        float meanGamma, p02Gamma, p50Gamma, p98Gamma;
        int light;
    }

    static final class Motion {
        /** Shift in pixels of the analysed image such that cur(x) ~ prev(x + d). */
        float dx, dy;
        /** 0..1; below ~0.15 the estimate is not trusted and the shift is zero. */
        float confidence;
        boolean valid;
    }

    private float[] prevHalf, prevFull;
    private int prevW, prevH, prevFullW;
    private float gain = 1f, black = 0f;

    /** Brightness statistics of a gamma-space luma image. */
    static Stats stats(float[] luma, int count) {
        Stats s = new Stats();
        if (count <= 0) { s.light = LIGHT_NONE; return s; }
        int[] hist = new int[256];
        double sum = 0;
        for (int i = 0; i < count; i++) {
            float v = luma[i];
            if (v < 0f) v = 0f; else if (v > 1f) v = 1f;
            sum += v;
            hist[Math.min(255, (int) (v * 255f + 0.5f))]++;
        }
        s.meanGamma = (float) (sum / count);
        s.p02Gamma = percentile(hist, count, 0.02f);
        s.p50Gamma = percentile(hist, count, 0.50f);
        s.p98Gamma = percentile(hist, count, 0.98f);
        s.light = s.meanGamma < NO_SIGNAL_GAMMA ? LIGHT_NONE
                : s.meanGamma < LOW_LIGHT_GAMMA ? LIGHT_LOW : LIGHT_OK;
        return s;
    }

    private static float percentile(int[] hist, int count, float q) {
        int target = Math.max(1, Math.round(count * q));
        int acc = 0;
        for (int i = 0; i < 256; i++) {
            acc += hist[i];
            if (acc >= target) return i / 255f;
        }
        return 1f;
    }

    /**
     * Global shift between the previous analysed frame and this one. Coarse
     * search on a 2x reduced image, refined at full analysis resolution with
     * a sub-pixel line fit. Means are removed so exposure changes do not bias it.
     */
    Motion motion(float[] luma, int w, int h) {
        Motion m = new Motion();
        int hw = w / 2, hh = h / 2;
        if (hw < 8 || hh < 8) { prevHalf = null; return m; }
        float[] half = new float[hw * hh];
        for (int y = 0; y < hh; y++)
            for (int x = 0; x < hw; x++) {
                int i = (2 * y) * w + 2 * x;
                half[y * hw + x] = 0.25f * (luma[i] + luma[i + 1] + luma[i + w] + luma[i + w + 1]);
            }
        removeMean(half);
        float[] full = luma.clone();
        removeMean(full);
        float[] prev = prevHalf, prevF = prevFull;
        boolean sameSize = prev != null && prevF != null && prevW == hw && prevH == hh && prevFullW == w;
        prevHalf = half; prevW = hw; prevH = hh;
        prevFull = full; prevFullW = w;
        if (!sameSize) return m;

        // Coarse: whole search window on the half-size image.
        int r = Math.max(2, Math.min(8, Math.min(hw, hh) / 6));
        float best = Float.MAX_VALUE, total = 0;
        int bx = 0, by = 0, valid = 0;
        for (int sy = -r; sy <= r; sy++)
            for (int sx = -r; sx <= r; sx++) {
                float c = sad(half, prev, hw, hh, sx, sy);
                if (c < Float.MAX_VALUE) { total += c; valid++; }
                if (c < best) { best = c; bx = sx; by = sy; }
            }
        if (valid == 0 || best == Float.MAX_VALUE) return m;
        float meanCost = total / valid;
        float contrast = meanCost <= 1e-6f ? 0f : (meanCost - best) / meanCost;
        // Flat or pure-noise frames: every shift costs the same, nothing to lock on.
        m.confidence = Math.max(0f, Math.min(1f, contrast * 2.5f));
        if (m.confidence < 0.15f) return m;

        // Fine: +-2 px around the coarse result at full analysis resolution.
        float[] fine = new float[25];
        float fbest = Float.MAX_VALUE;
        int fx = 2 * bx, fy = 2 * by, cx = fx, cy = fy;
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++) {
                float c = sad(full, prevF, w, h, cx + dx, cy + dy);
                fine[(dy + 2) * 5 + dx + 2] = c;
                if (c < fbest) { fbest = c; fx = cx + dx; fy = cy + dy; }
            }
        if (fbest == Float.MAX_VALUE) return m;
        int ix = fx - cx + 2, iy = fy - cy + 2;
        float subX = 0f, subY = 0f;
        if (ix > 0 && ix < 4) subX = vfit(fine[iy * 5 + ix - 1], fbest, fine[iy * 5 + ix + 1]);
        if (iy > 0 && iy < 4) subY = vfit(fine[(iy - 1) * 5 + ix], fbest, fine[(iy + 1) * 5 + ix]);
        m.dx = fx + subX;
        m.dy = fy + subY;
        m.valid = true;
        return m;
    }

    void resetMotion() { prevHalf = null; prevFull = null; }

    /** Sub-pixel minimum of a V-shaped cost (equiangular line fit), suited to absolute differences. */
    static float vfit(float a, float b, float c) {
        if (a == Float.MAX_VALUE || c == Float.MAX_VALUE) return 0f;
        float rise = Math.max(a, c) - b;
        if (rise <= 1e-9f) return 0f;
        float off = 0.5f * (a - c) / rise;
        return Math.max(-0.5f, Math.min(0.5f, off));
    }

    private static void removeMean(float[] a) {
        double s = 0;
        for (float v : a) s += v;
        float mean = (float) (s / a.length);
        for (int i = 0; i < a.length; i++) a[i] -= mean;
    }

    /** Mean absolute difference cur(x) - prev(x + s) over the overlap; MAX_VALUE if overlap is too small. */
    static float sad(float[] cur, float[] prev, int w, int h, int sx, int sy) {
        int x0 = Math.max(0, -sx), x1 = Math.min(w, w - sx);
        int y0 = Math.max(0, -sy), y1 = Math.min(h, h - sy);
        int count = (x1 - x0) * (y1 - y0);
        if (x1 <= x0 || y1 <= y0 || count < w * h / 2) return Float.MAX_VALUE;
        float s = 0;
        for (int y = y0; y < y1; y++) {
            int ci = y * w, pi = (y + sy) * w + sx;
            for (int x = x0; x < x1; x++) s += Math.abs(cur[ci + x] - prev[pi + x]);
        }
        return s / count;
    }

    /**
     * Digital gain and black level for the tone stage, in linear light.
     * Brings the median toward a comfortable level without exceeding maxGain,
     * keeps highlights from being pushed far past white and moves slowly to
     * avoid flicker.
     */
    void updateExposure(Stats s, float maxGain) {
        float p50 = Math.max(1e-4f, s.p50Gamma * s.p50Gamma);
        float p98 = Math.max(1e-4f, s.p98Gamma * s.p98Gamma);
        float target = 0.30f * 0.30f / p50;
        target = Math.min(target, Math.max(1f, 1.6f / p98));
        target = Math.max(1f, Math.min(maxGain, target));
        float k = 0.08f;
        gain = (float) Math.exp(Math.log(gain) + (Math.log(target) - Math.log(gain)) * k);
        float floor = s.p02Gamma * s.p02Gamma * gain * 0.9f;
        float targetBlack = Math.max(0f, Math.min(0.04f, floor));
        black += (targetBlack - black) * k;
    }

    float gain() { return gain; }
    float black() { return black; }
    void resetExposure() { gain = 1f; black = 0f; }
}
