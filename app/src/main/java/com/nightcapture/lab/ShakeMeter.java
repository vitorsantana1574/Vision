package com.nightcapture.lab;

/**
 * How much the phone is moving, as a level 0 (still), 1 (slow movement) or
 * 2 (fast movement). Pure Java, unit tested.
 *
 * The Redmi 15C has no gyroscope. Two cheaper signals are combined:
 *  - the rotation vector (accelerometer + compass): its angle is compared with
 *    the one from 250 ms earlier, never sample to sample, because the compass
 *    jitters by fractions of a degree and that jitter would look like fast
 *    rotation (the 0.7 test measured ~1000 px/s with the phone nearly still);
 *  - the accelerometer minus slow gravity, which catches shaking and tilting.
 * Rising is immediate; falling waits 700 ms so the exposure does not flicker.
 */
final class ShakeMeter {
    static final float ROT_LEVEL1 = 8f, ROT_LEVEL2 = 25f;     // degrees per second
    static final float ACC_LEVEL1 = 0.45f, ACC_LEVEL2 = 1.6f; // m/s^2, envelope
    static final long WINDOW_NS = 250_000_000L, HOLD_NS = 700_000_000L;

    private final float[][] rot = new float[64][];
    private final long[] rotT = new long[64];
    private int rotHead = 0, rotCount = 0;
    private float rotSpeed = 0f;

    private float gx, gy, gz, env;
    private boolean accInit = false;
    private long accLast;

    private int level = 0;
    private long belowSince = -1;

    /** @param r 3x3 rotation matrix (row-major, 9 values) */
    int onRotation(float[] r, long tNs) {
        rot[rotHead] = r.clone();
        rotT[rotHead] = tNs;
        rotHead = (rotHead + 1) % rot.length;
        rotCount = Math.min(rotCount + 1, rot.length);
        // Oldest sample at least WINDOW_NS old.
        int best = -1;
        for (int k = 1; k < rotCount; k++) {
            int i = Math.floorMod(rotHead - 1 - k, rot.length);
            if (tNs - rotT[i] >= WINDOW_NS) { best = i; break; }
        }
        if (best >= 0) {
            double trace = 0;
            for (int i = 0; i < 9; i++) trace += rot[best][i] * r[i];
            double deg = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (trace - 1) / 2))));
            rotSpeed = (float) (deg / ((tNs - rotT[best]) / 1e9));
        }
        return decide(tNs);
    }

    int onAcceleration(float x, float y, float z, long tNs) {
        if (!accInit) { gx = x; gy = y; gz = z; accInit = true; accLast = tNs; return level; }
        float dt = Math.max(0.001f, Math.min(0.2f, (tNs - accLast) / 1e9f));
        accLast = tNs;
        float a = dt / (0.4f + dt);
        gx += (x - gx) * a; gy += (y - gy) * a; gz += (z - gz) * a;
        float dx = x - gx, dy = y - gy, dz = z - gz;
        float m = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        env = m > env ? m : env + (m - env) * (dt / (0.3f + dt));
        return decide(tNs);
    }

    private int decide(long tNs) {
        int target = Math.max(rotSpeed > ROT_LEVEL2 ? 2 : rotSpeed > ROT_LEVEL1 ? 1 : 0,
                env > ACC_LEVEL2 ? 2 : env > ACC_LEVEL1 ? 1 : 0);
        if (target >= level) { level = target; belowSince = -1; }
        else {
            if (belowSince < 0) belowSince = tNs;
            if (tNs - belowSince >= HOLD_NS) { level = target; belowSince = -1; }
        }
        return level;
    }

    int level() { return level; }
    float rotationDegPerSecond() { return rotSpeed; }
    float accelerationEnvelope() { return env; }
}
