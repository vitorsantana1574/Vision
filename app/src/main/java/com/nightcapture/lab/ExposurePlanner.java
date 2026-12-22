package com.nightcapture.lab;

/**
 * Own auto-exposure for the night recorder (pure Java, unit tested).
 *
 * The camera's automatic exposure keeps the shutter open for the whole frame
 * in the dark (~41.7 ms at 24 FPS, measured in the Lab), so any hand movement
 * turns into blur that no filter can remove. This planner keeps the same total
 * light (exposure x ISO) but limits the exposure time according to how fast the
 * camera is moving, raising ISO instead; the temporal denoiser then removes the
 * extra noise where the image is still.
 *
 * Exposure times are multiples of the mains flicker period (8.33 ms for 60 Hz,
 * 10 ms for 50 Hz) so lamps do not cause banding.
 */
final class ExposurePlanner {
    static final class Plan {
        long exposureNs;
        int iso;
        long frameNs;
        long capNs;
    }

    static final double TARGET_GAMMA = 0.32;
    private final int isoMin, isoMax;
    private final long expMinNs, expMaxNs;
    private double total = -1;          // exposure (ns) x ISO
    private double capNs = -1;
    private long flickerStepNs = 8_333_333L;

    ExposurePlanner(int isoMin, int isoMax, long expMinNs, long expMaxNs) {
        this.isoMin = Math.max(50, isoMin);
        this.isoMax = Math.max(this.isoMin, isoMax);
        this.expMinNs = Math.max(10_000L, expMinNs);
        this.expMaxNs = Math.max(this.expMinNs, expMaxNs);
    }

    boolean seeded() { return total > 0; }

    /** Start from what the camera's own auto-exposure chose. */
    void seed(long exposureNs, int iso) {
        if (exposureNs > 0 && iso > 0) total = (double) exposureNs * iso;
    }

    /** 50 or 60 (Hz); anything else keeps the current value. */
    void setMainsHz(int hz) {
        if (hz == 50) flickerStepNs = 10_000_000L;
        else if (hz == 60) flickerStepNs = 8_333_333L;
    }

    double total() { return total; }

    /**
     * @param meanGamma   mean luma of the camera frame (0..1, gamma), before any of our gain
     * @param motionPxPerSec how fast the image moves on the sensor, in video pixels per second
     * @param blurPx      acceptable motion blur in video pixels
     * @param frameNs     frame duration for the chosen FPS
     */
    Plan update(double meanGamma, double motionPxPerSec, double blurPx, long frameNs) {
        if (total <= 0) total = frameNs * 0.8 * 800;
        double maxTotal = (double) Math.min(expMaxNs, frameNs) * isoMax;
        double minTotal = (double) expMinNs * isoMin;

        // Brightness loop, damped and with a dead band so it never hunts.
        if (meanGamma > 0.004) {
            double ratio = (TARGET_GAMMA * TARGET_GAMMA) / (meanGamma * meanGamma);
            if (ratio < 0.85 || ratio > 1.18) total *= clamp(Math.sqrt(ratio), 0.85, 1.15);
        } else {
            total *= 1.15; // nothing visible: open up as far as allowed
        }
        total = clamp(total, minTotal, maxTotal);

        // Exposure cap from motion: blur = speed x time. Fast to shorten, slow to lengthen.
        double longest = Math.min(expMaxNs, frameNs);
        double wanted = motionPxPerSec > 1 ? blurPx / motionPxPerSec * 1e9 : longest;
        wanted = clamp(wanted, Math.min(flickerStepNs, longest), longest);
        if (capNs < 0 || wanted < capNs) capNs = wanted;
        else capNs += (wanted - capNs) * 0.08;

        double exposure = Math.min(capNs, total / isoMin);
        exposure = Math.max(exposure, expMinNs);
        if (exposure >= flickerStepNs) exposure = Math.floor(exposure / flickerStepNs) * flickerStepNs;

        Plan p = new Plan();
        p.exposureNs = (long) exposure;
        p.iso = (int) Math.round(clamp(total / exposure, isoMin, isoMax));
        p.frameNs = frameNs;
        p.capNs = (long) capNs;
        // Do not keep asking for light that the capped exposure cannot deliver;
        // otherwise the image would flash bright when the camera stops moving.
        total = Math.min(total, (double) p.exposureNs * isoMax);
        return p;
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
