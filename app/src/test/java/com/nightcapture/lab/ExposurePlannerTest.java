package com.nightcapture.lab;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExposurePlannerTest {
    private static final long FRAME_24 = 41_666_667L;

    private ExposurePlanner planner() {
        // Redmi 15C back camera: ISO 50-16000, exposure 0.1-400 ms (capped at 12800 here).
        return new ExposurePlanner(100, 12800, 100_000L, 400_000_000L);
    }

    @Test public void stillCameraUsesTheWholeFrame() {
        ExposurePlanner p = planner();
        p.seed(41_668_000L, 7025);           // what the camera's AE chose in the Lab tests
        ExposurePlanner.Plan plan = p.update(ExposurePlanner.TARGET_GAMMA, 0, 3, FRAME_24);
        assertEquals(41_666_665L, plan.exposureNs, 10);  // 5 x 8.33 ms
        assertEquals(7025, plan.iso, 10);
    }

    @Test public void movingCameraShortensExposureAndRaisesIso() {
        ExposurePlanner p = planner();
        p.seed(41_668_000L, 2000);
        // 20 degrees/s ~ 380 px/s in 720p video; 3 px of blur allowed -> ~8 ms.
        ExposurePlanner.Plan plan = p.update(ExposurePlanner.TARGET_GAMMA, 380, 3, FRAME_24);
        assertTrue("exposure " + plan.exposureNs, plan.exposureNs <= 8_400_000L);
        double before = 41_668_000.0 * 2000, after = (double) plan.exposureNs * plan.iso;
        assertEquals(1.0, after / before, 0.02);     // same total light
    }

    @Test public void exposureIsFlickerSafe() {
        ExposurePlanner p = planner();
        p.seed(30_000_000L, 3000);
        ExposurePlanner.Plan plan = p.update(ExposurePlanner.TARGET_GAMMA, 150, 3, FRAME_24);
        double steps = plan.exposureNs / 8_333_333.0;
        assertEquals(Math.round(steps), steps, 0.001);
        p.setMainsHz(50);
        plan = p.update(ExposurePlanner.TARGET_GAMMA, 150, 3, FRAME_24);
        assertEquals(0, plan.exposureNs % 10_000_000L);
    }

    @Test public void capRecoversSlowlyAfterMovement() {
        ExposurePlanner p = planner();
        p.seed(20_000_000L, 2000);
        long fast = p.update(ExposurePlanner.TARGET_GAMMA, 1000, 3, FRAME_24).exposureNs;
        long next = p.update(ExposurePlanner.TARGET_GAMMA, 0, 3, FRAME_24).exposureNs;
        assertTrue(next < 20_000_000L);
        assertTrue(fast <= next);
    }

    @Test public void darkSceneOpensUpToLimitsWithoutOvershoot() {
        ExposurePlanner p = planner();
        p.seed(10_000_000L, 400);
        ExposurePlanner.Plan plan = null;
        for (int i = 0; i < 200; i++) plan = p.update(0.02, 0, 3, FRAME_24);
        assertTrue(plan.iso <= 12800);
        assertTrue(plan.exposureNs <= FRAME_24);
        assertEquals(12800, plan.iso);
    }

    @Test public void brightSceneComesDown() {
        ExposurePlanner p = planner();
        p.seed(40_000_000L, 6400);
        double t0 = p.total();
        for (int i = 0; i < 10; i++) p.update(0.8, 0, 3, FRAME_24);
        assertTrue(p.total() < t0 * 0.5);
    }
}
