package com.nightcapture.lab;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BrightCurveTest {
    @Test public void curveIsMonotonicWithFixedEnds() {
        for (int level = 0; level <= 2; level++) {
            float[] p = BrightCurve.points(level, 64);
            assertEquals(0f, p[0], 1e-6);
            assertEquals(0f, p[1], 1e-3);
            assertEquals(1f, p[p.length - 2], 1e-6);
            assertEquals(1f, p[p.length - 1], 1e-3);
            for (int i = 2; i < p.length; i += 2) {
                assertTrue(p[i] > p[i - 2]);
                assertTrue(p[i + 1] >= p[i - 1]);
            }
        }
    }

    @Test public void levelsLiftShadowsButNotWhite() {
        float x = 0.01f; // deep shadow
        float off = BrightCurve.map(x, BrightCurve.gain(0));
        float soft = BrightCurve.map(x, BrightCurve.gain(1));
        float strong = BrightCurve.map(x, BrightCurve.gain(2));
        assertTrue(soft > off * 1.3f);
        assertTrue(strong > soft);
        assertEquals(1f, BrightCurve.map(1f, BrightCurve.gain(2)), 1e-4);
    }

    @Test public void respectsCameraPointLimit() {
        assertEquals(32 * 2, BrightCurve.points(1, 32).length);
        assertEquals(64 * 2, BrightCurve.points(1, 1000).length);
    }
}
