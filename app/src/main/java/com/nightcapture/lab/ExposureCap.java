package com.nightcapture.lab;

/**
 * Sharpness while moving. The camera's own automatic exposure decides how much
 * light the scene needs (exposure x ISO). While the phone is still nothing is
 * touched. While it moves, the exposure is capped (16.7 ms for slow movement,
 * 8.3 ms for fast) and ISO goes up by the same factor, so the brightness stays
 * the same but the blur is 2.5-5x shorter. Caps are multiples of the mains
 * flicker period so lamps do not band. Pure Java, unit tested.
 */
final class ExposureCap {
    private ExposureCap() { }

    static final class Plan {
        boolean manual;
        long exposureNs;
        int iso;
    }

    static long cap(int shakeLevel, int mainsHz) {
        long step = mainsHz == 50 ? 10_000_000L : 8_333_333L;
        if (shakeLevel >= 2) return step;
        if (shakeLevel == 1) return 2 * step;
        return 0;
    }

    static Plan plan(long aeExposureNs, int aeIso, int shakeLevel, int mainsHz, int isoMin, int isoMax) {
        Plan p = new Plan();
        long cap = cap(shakeLevel, mainsHz);
        if (cap == 0 || aeExposureNs <= 0 || aeIso <= 0 || aeExposureNs <= cap * 1.05) return p;
        double total = (double) aeExposureNs * aeIso;
        p.manual = true;
        p.exposureNs = cap;
        p.iso = (int) Math.round(Math.max(isoMin, Math.min(isoMax, total / cap)));
        return p;
    }
}
