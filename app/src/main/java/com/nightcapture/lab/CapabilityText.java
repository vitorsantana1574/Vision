package com.nightcapture.lab;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java helpers for the diagnostic inventory. No Android classes here, so
 * this logic runs in the CI unit tests without a device.
 */
final class CapabilityText {
    private CapabilityText() { }

    /** GL/EGL extensions the processing pipeline plan (M1–M3) depends on. */
    static final String[] PLAN_GL_EXTENSIONS = {
        "GL_OES_EGL_image_external_essl3",
        "GL_EXT_YUV_target",
        "GL_EXT_disjoint_timer_query"
    };
    static final String[] PLAN_EGL_EXTENSIONS = {
        "EGL_ANDROID_presentation_time",
        "EGL_ANDROID_recordable"
    };

    /** Splits a GL/EGL extension string (space separated) into sorted unique names. */
    static List<String> splitExtensions(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String part : raw.trim().split("\\s+")) {
            if (!part.isEmpty() && !out.contains(part)) out.add(part);
        }
        out.sort(String::compareTo);
        return out;
    }

    /** True when the exact extension name is present (no substring matches). */
    static boolean hasExtension(List<String> extensions, String name) {
        return extensions != null && extensions.contains(name);
    }

    /**
     * Decodes the Vulkan API version stored in the
     * android.hardware.vulkan.version feature (VK_MAKE_VERSION encoding).
     */
    static String vulkanVersion(int encoded) {
        if (encoded <= 0) return "unknown";
        int major = (encoded >>> 22) & 0x7F;
        int minor = (encoded >>> 12) & 0x3FF;
        int patch = encoded & 0xFFF;
        return major + "." + minor + "." + patch;
    }

    /**
     * Decodes the android.hardware.vulkan.deqp.level feature, encoded as
     * (year << 16) | (month << 8) | day.
     */
    static String deqpLevel(int encoded) {
        if (encoded <= 0) return "unknown";
        int year = (encoded >>> 16) & 0xFFFF;
        int month = (encoded >>> 8) & 0xFF;
        int day = encoded & 0xFF;
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day);
    }

    /** Reads library names from a public.libraries.txt body, ignoring comments. */
    static List<String> publicLibraries(String body) {
        List<String> out = new ArrayList<>();
        if (body == null) return out;
        for (String line : body.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            String name = t.split("\\s+")[0];
            if (!out.contains(name)) out.add(name);
        }
        return out;
    }

    /** Library names that indicate an OpenCL runtime exposed to apps. */
    static List<String> openClLibraries(List<String> libraries) {
        List<String> out = new ArrayList<>();
        if (libraries == null) return out;
        for (String lib : libraries) {
            if (lib.toLowerCase(Locale.US).contains("opencl")) out.add(lib);
        }
        return out;
    }

    /** Human-readable name of a Camera2 SENSOR_INFO_TIMESTAMP_SOURCE value. */
    static String timestampSource(Integer value) {
        if (value == null) return "not_reported";
        switch (value) {
            case 0: return "UNKNOWN";
            case 1: return "REALTIME";
            default: return "other_" + value;
        }
    }
}
