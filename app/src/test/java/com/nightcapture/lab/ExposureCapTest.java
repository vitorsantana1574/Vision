package com.nightcapture.lab;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExposureCapTest {
    @Test public void stillPhoneKeepsCameraExposure() {
        assertFalse(ExposureCap.plan(41_666_000L, 3000, 0, 60, 100, 12800).manual);
    }

    @Test public void slowMovementCapsAt16msWithSameLight() {
        ExposureCap.Plan p = ExposureCap.plan(41_666_000L, 3000, 1, 60, 100, 12800);
        assertTrue(p.manual);
        assertEquals(16_666_666L, p.exposureNs);
        assertEquals(41_666_000.0 * 3000, (double) p.exposureNs * p.iso, 41_666_000.0 * 3000 * 0.001);
    }

    @Test public void fastMovementCapsAt8msAndLimitsIso() {
        ExposureCap.Plan p = ExposureCap.plan(41_666_000L, 7000, 2, 60, 100, 12800);
        assertEquals(8_333_333L, p.exposureNs);
        assertEquals(12800, p.iso);
    }

    @Test public void shortExposureNeedsNoChange() {
        assertFalse(ExposureCap.plan(10_000_000L, 800, 1, 60, 100, 12800).manual);
    }

    @Test public void fiftyHertzUsesTenMsSteps() {
        assertEquals(20_000_000L, ExposureCap.cap(1, 50));
        assertEquals(10_000_000L, ExposureCap.cap(2, 50));
    }
}
