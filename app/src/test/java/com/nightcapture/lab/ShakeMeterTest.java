package com.nightcapture.lab;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Random;
import org.junit.Test;

public class ShakeMeterTest {
    private static final long STEP = 20_000_000L; // 50 Hz sensor

    /** Rotation about the vertical axis (a horizontal pan), row-major. */
    private static float[] yaw(double deg) {
        double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
        return new float[]{(float) c, (float) -s, 0, (float) s, (float) c, 0, 0, 0, 1};
    }

    @Test public void stillPhoneWithCompassJitterIsLevelZero() {
        ShakeMeter m = new ShakeMeter();
        Random r = new Random(1);
        int level = 0;
        for (int i = 0; i < 250; i++) {
            long t = i * STEP;
            level = Math.max(level, m.onRotation(yaw(r.nextGaussian() * 0.4), t));
            m.onAcceleration((float) (r.nextGaussian() * 0.05), (float) (9.8 + r.nextGaussian() * 0.05),
                    (float) (r.nextGaussian() * 0.05), t);
        }
        assertEquals(0, level);
    }

    @Test public void slowPanIsLevelOneAndFastPanIsLevelTwo() {
        ShakeMeter m = new ShakeMeter();
        for (int i = 0; i < 50; i++) m.onRotation(yaw(i * STEP / 1e9 * 15), i * STEP);
        assertEquals(1, m.level());
        ShakeMeter f = new ShakeMeter();
        for (int i = 0; i < 50; i++) f.onRotation(yaw(i * STEP / 1e9 * 45), i * STEP);
        assertEquals(2, f.level());
    }

    @Test public void handShakeIsDetectedByAccelerometer() {
        ShakeMeter m = new ShakeMeter();
        for (int i = 0; i < 100; i++) {
            double t = i * STEP / 1e9;
            m.onAcceleration((float) (0.9 * Math.sin(2 * Math.PI * 3 * t)), 9.8f, 0, i * STEP);
        }
        assertTrue(m.level() >= 1);
    }

    @Test public void levelFallsOnlyAfterHold() {
        ShakeMeter m = new ShakeMeter();
        long t = 0;
        for (int i = 0; i < 50; i++, t += STEP) m.onRotation(yaw(i * STEP / 1e9 * 45), t);
        assertEquals(2, m.level());
        double last = 49 * STEP / 1e9 * 45;
        for (int i = 0; i < 25; i++, t += STEP) m.onRotation(yaw(last), t); // 0.5 s still
        assertEquals(2, m.level());
        for (int i = 0; i < 40; i++, t += STEP) m.onRotation(yaw(last), t);  // +0.8 s
        assertEquals(0, m.level());
    }
}
