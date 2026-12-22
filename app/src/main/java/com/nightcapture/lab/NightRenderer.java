package com.nightcapture.lab;

import android.graphics.SurfaceTexture;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Surface;
import java.io.FileDescriptor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Owns the GL thread: receives camera frames through a SurfaceTexture, runs the
 * night pipeline (see NightShaders) and draws the result to the screen and,
 * while recording, to the H.264 encoder. The camera itself is not touched when
 * recording starts or stops, which keeps the capture session stable.
 */
final class NightRenderer implements SurfaceTexture.OnFrameAvailableListener {
    static final int LEVEL_OFF = 0, LEVEL_NORMAL = 1, LEVEL_STRONG = 2;

    interface Listener {
        /** Called on the GL thread when the camera can start sending frames. */
        void onInputReady(SurfaceTexture texture);
        void onStats(Stats stats);
        void onFailure(String message);
    }

    interface StopCallback { void onStopped(boolean ok, long frames); }

    static final class Stats {
        float fps, processMs, gain, meanGamma, motionConfidence;
        int light, level;
        boolean recording, halfFloat, lite;
        float motionPxPerSecond;
        long recordedFrames;
        int width, height;
    }

    private static final float[] IDENTITY = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};
    /** Upright portrait texture -> landscape encoder frame shown with a 90 degree hint. */
    private static final float[] TO_LANDSCAPE = {0,-1,0,0, 1,0,0,0, 0,0,1,0, 0,1,0,1};
    private static final int ANALYSIS_DIV = 8;

    private final Listener listener;
    private final int bufferWidth, bufferHeight;
    private HandlerThread thread;
    private Handler gl;
    private EglCore egl;
    private EGLSurface pbuffer, display;
    private int displayW, displayH;
    private SurfaceTexture input;
    private int oesTex;
    private int progInput, progAnalysis, progTemporal, progFinish, progOutput;
    private final HashMap<String, Integer> locations = new HashMap<>();
    private FloatBuffer quadPos, quadTex;

    private int width, height, smallW, smallH;
    private boolean rotated, halfFloat = true;
    private int[] cur, small, fin;
    private final int[][] hist = new int[2][];
    private int histIndex = 0;
    private boolean histValid = false;
    private ByteBuffer readback;
    private float[] luma;
    private final float[] texMatrix = new float[16];
    private final FrameAnalyzer analyzer = new FrameAnalyzer();
    private FrameAnalyzer.Stats lastStats = new FrameAnalyzer.Stats();
    private float lastConfidence;

    private volatile int level = LEVEL_NORMAL;
    private volatile boolean compare = false;
    /** Light mode for slow phones: temporal denoise only, no spatial pass taps. */
    private volatile boolean lite = false;
    /** Latest raw-frame brightness and image speed, read by the camera's exposure loop. */
    private volatile float rawMeanGamma = -1f, imageMotionPx = 0f;
    private long prevTs = 0;
    private int lastLevel = -1;
    private long lastFrameNs = 0;

    private ProcessedVideoEncoder encoder;
    private EGLSurface encoderSurface;
    private int encW, encH;
    private long recordStartNs = -1;

    private long statFrames = 0, statStartMs = 0;
    private double statProcessMs = 0;
    private boolean failed = false;

    NightRenderer(Listener listener, int bufferWidth, int bufferHeight) {
        this.listener = listener;
        this.bufferWidth = bufferWidth;
        this.bufferHeight = bufferHeight;
    }

    void start() {
        thread = new HandlerThread("vision-gl");
        thread.start();
        gl = new Handler(thread.getLooper());
        gl.post(() -> {
            try {
                egl = new EglCore();
                pbuffer = egl.pbuffer(16, 16);
                egl.makeCurrent(pbuffer);
                progInput = program(NightShaders.VERTEX, NightShaders.INPUT);
                progAnalysis = program(NightShaders.VERTEX, NightShaders.ANALYSIS);
                progTemporal = program(NightShaders.VERTEX, NightShaders.TEMPORAL);
                progFinish = program(NightShaders.VERTEX, NightShaders.FINISH);
                progOutput = program(NightShaders.VERTEX, NightShaders.OUTPUT);
                quadPos = floats(-1, -1, 1, -1, -1, 1, 1, 1);
                quadTex = floats(0, 0, 1, 0, 0, 1, 1, 1);
                int[] t = new int[1];
                GLES30.glGenTextures(1, t, 0);
                oesTex = t[0];
                GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
                GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
                GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
                GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
                input = new SurfaceTexture(oesTex);
                input.setDefaultBufferSize(bufferWidth, bufferHeight);
                input.setOnFrameAvailableListener(this, gl);
                listener.onInputReady(input);
            } catch (Throwable e) {
                fail("Processamento de vídeo indisponível: " + e.getMessage());
            }
        });
    }

    void setLevel(int value) { level = value; }
    void setCompare(boolean value) { compare = value; }
    void setLite(boolean value) { lite = value; }
    boolean isLite() { return lite; }
    float rawMeanGamma() { return rawMeanGamma; }
    /** Image speed in video pixels per second, from the frame-to-frame alignment. */
    float imageMotionPxPerSecond() { return imageMotionPx; }

    void setDisplay(Surface surface, int w, int h) {
        if (gl == null) return;
        gl.post(() -> {
            if (egl == null) return;
            try {
                if (display != null) { egl.makeCurrent(pbuffer); egl.release(display); }
                display = egl.windowSurface(surface);
                displayW = w; displayH = h;
            } catch (Throwable e) {
                display = null;
                fail("Tela de prévia: " + e.getMessage());
            }
        });
    }

    /** Blocks until the screen surface is no longer used (required by surfaceDestroyed). */
    void clearDisplay() {
        runAndWait(() -> {
            if (egl != null && display != null) {
                egl.makeCurrent(pbuffer);
                egl.release(display);
            }
            display = null;
        }, 1500);
    }

    /** Starts writing processed frames to fd. Returns false if the pipeline is not running yet. */
    boolean startRecording(FileDescriptor fd, int fps) {
        final boolean[] ok = {false};
        runAndWait(() -> {
            if (egl == null || width == 0 || encoder != null || failed) return;
            try {
                encW = rotated ? height : width;
                encH = rotated ? width : height;
                int bitrate = encW * encH >= 1280 * 720 ? 8_000_000 : 5_000_000;
                encoder = new ProcessedVideoEncoder(fd, encW, encH, fps, bitrate, rotated ? 90 : 0);
                encoderSurface = egl.windowSurface(encoder.inputSurface());
                recordStartNs = -1;
                ok[0] = true;
            } catch (Throwable e) {
                releaseEncoder();
                fail("Codificador de vídeo: " + e.getMessage());
            }
        }, 3000);
        return ok[0];
    }

    void stopRecording(StopCallback callback) {
        if (gl == null) { callback.onStopped(false, 0); return; }
        gl.post(() -> finishRecording(callback));
    }

    /** For onPause: finalize the MP4 before the activity goes away. */
    void stopRecordingBlocking(StopCallback callback) {
        runAndWait(() -> finishRecording(callback), 5000);
    }

    private void finishRecording(StopCallback callback) {
        if (encoder == null) { callback.onStopped(false, 0); return; }
        boolean ok = encoder.finish();
        long frames = encoder.framesWritten();
        releaseEncoder();
        callback.onStopped(ok, frames);
    }

    private void releaseEncoder() {
        if (egl != null && encoderSurface != null) {
            try { egl.makeCurrent(pbuffer); } catch (Throwable ignored) { }
            egl.release(encoderSurface);
        }
        encoderSurface = null;
        encoder = null;
    }

    boolean isRecording() { return encoder != null; }

    /** Waits until work already queued on the GL thread (such as a stop) has run. */
    void waitIdle() { runAndWait(() -> { }, 5000); }

    void release() {
        if (gl == null) return;
        runAndWait(() -> {
            if (encoder != null) { encoder.finish(); releaseEncoder(); }
            if (input != null) { input.setOnFrameAvailableListener(null); input.release(); input = null; }
            if (egl != null) {
                if (display != null) { try { egl.makeCurrent(pbuffer); } catch (Throwable ignored) { } egl.release(display); display = null; }
                deleteTargets();
                egl.release(pbuffer);
                egl.release();
                egl = null;
            }
        }, 5000);
        thread.quitSafely();
        gl = null;
    }

    @Override public void onFrameAvailable(SurfaceTexture st) {
        if (egl == null || input == null) return;
        try {
            renderFrame();
        } catch (Throwable e) {
            if (encoder != null) {
                try { encoder.finish(); } catch (Throwable ignored) { }
                releaseEncoder();
            }
            fail("Erro no processamento: " + e.getMessage());
        }
    }

    private void renderFrame() {
        long t0 = SystemClock.elapsedRealtimeNanos();
        egl.makeCurrent(display != null ? display : pbuffer);
        input.updateTexImage();
        input.getTransformMatrix(texMatrix);
        long ts = input.getTimestamp();
        if (ts == 0) ts = System.nanoTime();
        ensureTargets();

        int lvl = level;
        if (lvl != lastLevel || (lastFrameNs > 0 && ts - lastFrameNs > 250_000_000L)) {
            histValid = false;
            analyzer.resetMotion();
            if (lvl != lastLevel && lvl == LEVEL_OFF) analyzer.resetExposure();
        }
        lastLevel = lvl;
        lastFrameNs = ts;

        // 1. camera -> linear RGB
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, cur[1]);
        GLES30.glViewport(0, 0, width, height);
        GLES30.glUseProgram(progInput);
        bindTexture(progInput, "uTex", 0, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
        drawQuad(progInput, texMatrix, 1f, 1f);

        // 2. analysis (always: drives the light indicator)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, small[1]);
        GLES30.glViewport(0, 0, smallW, smallH);
        GLES30.glUseProgram(progAnalysis);
        bindTexture(progAnalysis, "uTex", 0, GLES30.GL_TEXTURE_2D, cur[0]);
        GLES30.glUniform2f(loc(progAnalysis, "uTexel"), 1f / width, 1f / height);
        drawQuad(progAnalysis, IDENTITY, 1f, 1f);
        readback.clear();
        GLES30.glReadPixels(0, 0, smallW, smallH, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, readback);
        int n = smallW * smallH;
        for (int i = 0; i < n; i++) {
            int r = readback.get(i * 4) & 0xff, g = readback.get(i * 4 + 1) & 0xff;
            luma[i] = r < 30 ? g / (255f * 8f) : r / 255f;
        }
        FrameAnalyzer.Stats stats = FrameAnalyzer.stats(luma, n);
        lastStats = stats;
        rawMeanGamma = stats.meanGamma;
        // Global motion is measured at every level: the exposure loop needs it.
        FrameAnalyzer.Motion m = analyzer.motion(luma, smallW, smallH);
        lastConfidence = m.confidence;
        double dtSec = prevTs > 0 && ts > prevTs ? (ts - prevTs) / 1e9 : 1.0 / 24;
        prevTs = ts;
        if (m.valid) {
            float px = (float) (Math.hypot(m.dx, m.dy) * ANALYSIS_DIV / Math.max(1e-3, dtSec));
            imageMotionPx = px > imageMotionPx ? px : imageMotionPx * 0.85f + px * 0.15f;
        } else imageMotionPx *= 0.9f;

        int outTex;
        boolean outLinear;
        if (lvl == LEVEL_OFF) {
            outTex = cur[0];
            outLinear = false;
        } else {
            analyzer.updateExposure(stats, lvl == LEVEL_STRONG ? 8f : 4f);
            float sx = m.valid ? m.dx / smallW : 0f, sy = m.valid ? m.dy / smallH : 0f;
            float alphaMin = lvl == LEVEL_STRONG ? 0.125f : 0.25f;
            // Alignment not trusted or a big jump: lean on the current frame to avoid ghosts.
            if (!m.valid || Math.hypot(m.dx, m.dy) > 6) alphaMin = Math.max(alphaMin, 0.5f);

            // 3. temporal (motion compensated, motion adaptive)
            int[] src = hist[histIndex], dst = hist[1 - histIndex];
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst[1]);
            GLES30.glViewport(0, 0, width, height);
            GLES30.glUseProgram(progTemporal);
            bindTexture(progTemporal, "uCur", 0, GLES30.GL_TEXTURE_2D, cur[0]);
            bindTexture(progTemporal, "uHist", 1, GLES30.GL_TEXTURE_2D, src[0]);
            GLES30.glUniform2f(loc(progTemporal, "uShift"), sx, sy);
            GLES30.glUniform2f(loc(progTemporal, "uTexel"), 1f / width, 1f / height);
            GLES30.glUniform1f(loc(progTemporal, "uAlphaMin"), alphaMin);
            GLES30.glUniform1f(loc(progTemporal, "uNoiseK"), lvl == LEVEL_STRONG ? 0.040f : 0.030f);
            GLES30.glUniform1f(loc(progTemporal, "uReset"), histValid ? 0f : 1f);
            GLES30.glUniform1f(loc(progTemporal, "uCountScale"), halfFloat ? 1f : 1f / 30f);
            drawQuad(progTemporal, IDENTITY, 1f, 1f);
            histIndex = 1 - histIndex;
            histValid = true;

            // 4. spatial denoise + tone
            float darkness = Math.max(0f, Math.min(1f, stats.meanGamma / 0.15f));
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fin[1]);
            GLES30.glViewport(0, 0, width, height);
            GLES30.glUseProgram(progFinish);
            bindTexture(progFinish, "uTex", 0, GLES30.GL_TEXTURE_2D, dst[0]);
            GLES30.glUniform2f(loc(progFinish, "uTexel"), 1f / width, 1f / height);
            GLES30.glUniform1f(loc(progFinish, "uGain"), analyzer.gain());
            GLES30.glUniform1f(loc(progFinish, "uBlack"), analyzer.black());
            GLES30.glUniform1f(loc(progFinish, "uSpatial"), lite ? 0f : lvl == LEVEL_STRONG ? 1.6f : 1.0f);
            GLES30.glUniform1f(loc(progFinish, "uChroma"), lvl == LEVEL_STRONG ? 0.9f : 0.6f);
            GLES30.glUniform1f(loc(progFinish, "uSat"), (lvl == LEVEL_STRONG ? 0.85f : 0.95f) * (0.6f + 0.4f * darkness));
            GLES30.glUniform1f(loc(progFinish, "uCountScale"), halfFloat ? 1f : 1f / 30f);
            drawQuad(progFinish, IDENTITY, 1f, 1f);
            outTex = fin[0];
            outLinear = false;
        }

        // 5a. screen (A/B: hold to see the camera frame without processing)
        if (display != null) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
            GLES30.glViewport(0, 0, displayW, displayH);
            GLES30.glClearColor(0f, 0f, 0f, 1f);
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
            float imgAspect = (float) width / height, scrAspect = (float) displayW / Math.max(1, displayH);
            float px = 1f, py = 1f;
            if (scrAspect < imgAspect) py = scrAspect / imgAspect; else px = imgAspect / scrAspect;
            boolean showOriginal = compare && lvl != LEVEL_OFF;
            blit(showOriginal ? cur[0] : outTex, !showOriginal && outLinear, IDENTITY, px, py);
            egl.swap(display);
        }

        // 5b. encoder
        if (encoder != null) {
            egl.makeCurrent(encoderSurface);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
            GLES30.glViewport(0, 0, encW, encH);
            blit(outTex, outLinear, rotated ? TO_LANDSCAPE : IDENTITY, 1f, 1f);
            if (recordStartNs < 0) recordStartNs = ts;
            egl.presentationTime(encoderSurface, ts - recordStartNs);
            egl.swap(encoderSurface);
            encoder.drain(false);
            egl.makeCurrent(display != null ? display : pbuffer);
        }

        statFrames++;
        statProcessMs += (SystemClock.elapsedRealtimeNanos() - t0) / 1e6;
        long now = SystemClock.elapsedRealtime();
        if (statStartMs == 0) statStartMs = now;
        if (now - statStartMs >= 700) {
            Stats s = new Stats();
            s.fps = statFrames * 1000f / (now - statStartMs);
            s.processMs = (float) (statProcessMs / Math.max(1, statFrames));
            s.gain = lvl == LEVEL_OFF ? 1f : analyzer.gain();
            s.meanGamma = lastStats.meanGamma;
            s.light = lastStats.light;
            s.level = lvl;
            s.motionConfidence = lastConfidence;
            s.recording = encoder != null;
            s.recordedFrames = encoder == null ? 0 : encoder.framesWritten();
            s.halfFloat = halfFloat;
            s.lite = lite;
            s.motionPxPerSecond = imageMotionPx;
            s.width = width; s.height = height;
            statFrames = 0; statProcessMs = 0; statStartMs = now;
            listener.onStats(s);
        }
    }

    private void blit(int tex, boolean linear, float[] matrix, float px, float py) {
        GLES30.glUseProgram(progOutput);
        bindTexture(progOutput, "uTex", 0, GLES30.GL_TEXTURE_2D, tex);
        GLES30.glUniform1f(loc(progOutput, "uLinear"), linear ? 1f : 0f);
        drawQuad(progOutput, matrix, px, py);
    }

    private void ensureTargets() {
        rotated = Math.abs(texMatrix[0]) < 0.5f;
        int w = rotated ? bufferHeight : bufferWidth, h = rotated ? bufferWidth : bufferHeight;
        if (w == width && h == height && cur != null) return;
        deleteTargets();
        width = w; height = h;
        smallW = Math.max(16, w / ANALYSIS_DIV);
        smallH = Math.max(16, h / ANALYSIS_DIV);
        halfFloat = true;
        cur = target(w, h, false);
        hist[0] = target(w, h, true);
        hist[1] = target(w, h, true);
        if (hist[0] == null || hist[1] == null) {
            deleteTargets();
            width = w; height = h;
            halfFloat = false;
            cur = target(w, h, false);
            hist[0] = target(w, h, false);
            hist[1] = target(w, h, false);
        }
        fin = target(w, h, false);
        small = target(smallW, smallH, false);
        if (cur == null || fin == null || small == null || hist[0] == null || hist[1] == null)
            throw new IllegalStateException("A GPU recusou as texturas de processamento");
        readback = ByteBuffer.allocateDirect(smallW * smallH * 4).order(ByteOrder.nativeOrder());
        luma = new float[smallW * smallH];
        histValid = false;
        analyzer.resetMotion();
    }

    /** Returns {texture, framebuffer} or null if the format is not renderable. */
    private int[] target(int w, int h, boolean f16) {
        int[] t = new int[1], f = new int[1];
        GLES30.glGenTextures(1, t, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0]);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, f16 ? GLES30.GL_RGBA16F : GLES30.GL_RGBA8, w, h, 0,
                GLES30.GL_RGBA, f16 ? GLES30.GL_HALF_FLOAT : GLES30.GL_UNSIGNED_BYTE, null);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glGenFramebuffers(1, f, 0);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, f[0]);
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, t[0], 0);
        int status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            GLES30.glDeleteFramebuffers(1, f, 0);
            GLES30.glDeleteTextures(1, t, 0);
            return null;
        }
        return new int[]{t[0], f[0]};
    }

    private void deleteTargets() {
        int[][] all = {cur, hist[0], hist[1], fin, small};
        for (int[] x : all) {
            if (x == null) continue;
            GLES30.glDeleteFramebuffers(1, new int[]{x[1]}, 0);
            GLES30.glDeleteTextures(1, new int[]{x[0]}, 0);
        }
        cur = fin = small = null;
        hist[0] = hist[1] = null;
        width = height = 0;
    }

    private void bindTexture(int prog, String name, int unit, int target, int tex) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit);
        GLES30.glBindTexture(target, tex);
        GLES30.glUniform1i(loc(prog, name), unit);
    }

    private void drawQuad(int prog, float[] matrix, float px, float py) {
        int aPos = GLES30.glGetAttribLocation(prog, "aPos");
        int aTex = GLES30.glGetAttribLocation(prog, "aTex");
        GLES30.glEnableVertexAttribArray(aPos);
        GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 0, quadPos);
        GLES30.glEnableVertexAttribArray(aTex);
        GLES30.glVertexAttribPointer(aTex, 2, GLES30.GL_FLOAT, false, 0, quadTex);
        GLES30.glUniformMatrix4fv(loc(prog, "uTexMatrix"), 1, false, matrix, 0);
        GLES30.glUniform2f(loc(prog, "uPosScale"), px, py);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
        GLES30.glDisableVertexAttribArray(aPos);
        GLES30.glDisableVertexAttribArray(aTex);
    }

    private int loc(int prog, String name) {
        String key = prog + ":" + name;
        Integer v = locations.get(key);
        if (v == null) { v = GLES30.glGetUniformLocation(prog, name); locations.put(key, v); }
        return v;
    }

    private static int program(String vs, String fs) {
        int v = shader(GLES30.GL_VERTEX_SHADER, vs), f = shader(GLES30.GL_FRAGMENT_SHADER, fs);
        int p = GLES30.glCreateProgram();
        GLES30.glAttachShader(p, v);
        GLES30.glAttachShader(p, f);
        GLES30.glLinkProgram(p);
        int[] ok = new int[1];
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("Shader não ligou: " + GLES30.glGetProgramInfoLog(p));
        return p;
    }

    private static int shader(int type, String src) {
        int s = GLES30.glCreateShader(type);
        GLES30.glShaderSource(s, src);
        GLES30.glCompileShader(s);
        int[] ok = new int[1];
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("Shader não compilou: " + GLES30.glGetShaderInfoLog(s));
        return s;
    }

    private static FloatBuffer floats(float... v) {
        FloatBuffer b = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(v).position(0);
        return b;
    }

    private void fail(String message) {
        if (failed) return;
        failed = true;
        listener.onFailure(message);
    }

    private void runAndWait(Runnable r, long timeoutMs) {
        Handler h = gl;
        if (h == null) return;
        if (Thread.currentThread() == thread) { r.run(); return; }
        CountDownLatch done = new CountDownLatch(1);
        boolean posted = h.post(() -> { try { r.run(); } finally { done.countDown(); } });
        if (!posted) return;
        try { done.await(timeoutMs, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
    }
}
