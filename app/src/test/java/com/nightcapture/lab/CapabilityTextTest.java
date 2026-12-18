package com.nightcapture.lab;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class CapabilityTextTest {
    @Test public void splitsAndSortsExtensions() {
        List<String> ext = CapabilityText.splitExtensions("  GL_b GL_a\nGL_b  GL_c ");
        assertEquals(Arrays.asList("GL_a", "GL_b", "GL_c"), ext);
        assertTrue(CapabilityText.splitExtensions(null).isEmpty());
        assertTrue(CapabilityText.splitExtensions("   ").isEmpty());
    }

    @Test public void extensionMatchIsExact() {
        List<String> ext = CapabilityText.splitExtensions("GL_OES_EGL_image_external GL_EXT_YUV_target");
        assertFalse(CapabilityText.hasExtension(ext, "GL_OES_EGL_image_external_essl3"));
        assertTrue(CapabilityText.hasExtension(ext, "GL_EXT_YUV_target"));
        assertFalse(CapabilityText.hasExtension(null, "GL_EXT_YUV_target"));
    }

    @Test public void decodesVulkanVersion() {
        assertEquals("1.1.0", CapabilityText.vulkanVersion((1 << 22) | (1 << 12)));
        assertEquals("1.3.255", CapabilityText.vulkanVersion((1 << 22) | (3 << 12) | 255));
        assertEquals("unknown", CapabilityText.vulkanVersion(0));
    }

    @Test public void decodesDeqpLevel() {
        assertEquals("2024-03-01", CapabilityText.deqpLevel((2024 << 16) | (3 << 8) | 1));
        assertEquals("unknown", CapabilityText.deqpLevel(0));
    }

    @Test public void readsPublicLibrariesAndFindsOpenCl() {
        String body = "# comment\nlibOpenCL.so\n\nlibfoo.so 64\nlibOpenCL.so\n";
        List<String> libs = CapabilityText.publicLibraries(body);
        assertEquals(Arrays.asList("libOpenCL.so", "libfoo.so"), libs);
        assertEquals(Arrays.asList("libOpenCL.so"), CapabilityText.openClLibraries(libs));
        assertTrue(CapabilityText.publicLibraries(null).isEmpty());
    }

    @Test public void namesTimestampSource() {
        assertEquals("UNKNOWN", CapabilityText.timestampSource(0));
        assertEquals("REALTIME", CapabilityText.timestampSource(1));
        assertEquals("not_reported", CapabilityText.timestampSource(null));
    }
}
