package com.nightcapture.lab;

import android.graphics.SurfaceTexture;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Preview owned by the recording service. The camera writes into a
 * SurfaceTexture that this thread always drains (so the camera never waits for
 * the screen), and copies the image to the app window only when one is
 * visible. No processing: one texture read per pixel. The recorded video does
 * not pass through here at all.
 */
final class PreviewBlitter {
    private static final float[] POS = {-1, -1, 1, -1, -1, 1, 1, 1};
    private static final float[] TEX = {0, 0, 1, 0, 0, 1, 1, 1};

    private final HandlerThread thread = new HandlerThread("vision-preview");
    private final Handler handler;
    private final int bufferW, bufferH;
    private EglCore egl;
    private EGLSurface pbuffer, window;
    private int windowW, windowH, program, texture;
    private SurfaceTexture texSurface;
    private Surface surface;
    private final float[] matrix = new float[16];
    private FloatBuffer pos, tex;
    private volatile boolean drawEnabled = true;
    private volatile long frames = 0;

    PreviewBlitter(int bufferW, int bufferH) {
        this.bufferW = bufferW;
        this.bufferH = bufferH;
        thread.start();
        handler = new Handler(thread.getLooper());
        CountDownLatch ready = new CountDownLatch(1);
        handler.post(() -> { init(); ready.countDown(); });
        try { ready.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
    }

    Surface surface() { return surface; }
    long frames() { return frames; }
    void setDrawEnabled(boolean value) { drawEnabled = value; }

    private void init() {
        egl = new EglCore();
        pbuffer = egl.pbuffer(1, 1);
        egl.makeCurrent(pbuffer);
        int[] t = new int[1];
        GLES30.glGenTextures(1, t, 0);
        texture = t[0];
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture);
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        texSurface = new SurfaceTexture(texture);
        texSurface.setDefaultBufferSize(bufferW, bufferH);
        texSurface.setOnFrameAvailableListener(st -> onFrame(), handler);
        surface = new Surface(texSurface);
        program = link(NightShaders.VERTEX, NightShaders.INPUT);
        pos = buffer(POS);
        tex = buffer(TEX);
    }

    private static FloatBuffer buffer(float[] v) {
        FloatBuffer b = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(v).position(0);
        return b;
    }

    private static int compile(int type, String src) {
        int s = GLES30.glCreateShader(type);
        GLES30.glShaderSource(s, src);
        GLES30.glCompileShader(s);
        int[] ok = new int[1];
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("shader: " + GLES30.glGetShaderInfoLog(s));
        return s;
    }

    private static int link(String vs, String fs) {
        int p = GLES30.glCreateProgram();
        GLES30.glAttachShader(p, compile(GLES30.GL_VERTEX_SHADER, vs));
        GLES30.glAttachShader(p, compile(GLES30.GL_FRAGMENT_SHADER, fs));
        GLES30.glLinkProgram(p);
        int[] ok = new int[1];
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("link: " + GLES30.glGetProgramInfoLog(p));
        return p;
    }

    private void onFrame() {
        if (texSurface == null) return;
        try {
            egl.makeCurrent(window != null ? window : pbuffer);
            texSurface.updateTexImage();
            frames++;
            if (window == null || !drawEnabled) return;
            texSurface.getTransformMatrix(matrix);
            boolean rotated = Math.abs(matrix[0]) < 0.5f;
            float cw = rotated ? bufferH : bufferW, ch = rotated ? bufferW : bufferH;
            float s = Math.min(windowW / cw, windowH / ch);
            GLES30.glViewport(0, 0, windowW, windowH);
            GLES30.glClearColor(0, 0, 0, 1);
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
            GLES30.glUseProgram(program);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture);
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uTex"), 0);
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(program, "uTexMatrix"), 1, false, matrix, 0);
            GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "uPosScale"), cw * s / windowW, ch * s / windowH);
            int aPos = GLES30.glGetAttribLocation(program, "aPos"), aTex = GLES30.glGetAttribLocation(program, "aTex");
            GLES30.glEnableVertexAttribArray(aPos);
            GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 0, pos);
            GLES30.glEnableVertexAttribArray(aTex);
            GLES30.glVertexAttribPointer(aTex, 2, GLES30.GL_FLOAT, false, 0, tex);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
            egl.swap(window);
        } catch (RuntimeException e) {
            dropWindow();
        }
    }

    void setWindow(Surface s, int w, int h) {
        handler.post(() -> {
            dropWindow();
            try {
                window = egl.windowSurface(s);
                windowW = w;
                windowH = h;
            } catch (RuntimeException e) { window = null; }
        });
    }

    /** Blocks until the window is no longer used (call from surfaceDestroyed). */
    void clearWindow() {
        CountDownLatch done = new CountDownLatch(1);
        handler.post(() -> { dropWindow(); done.countDown(); });
        try { done.await(1, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
    }

    private void dropWindow() {
        if (window == null) return;
        try { egl.makeCurrent(pbuffer); } catch (RuntimeException ignored) { }
        egl.release(window);
        window = null;
    }

    void release() {
        handler.post(() -> {
            dropWindow();
            if (surface != null) surface.release();
            if (texSurface != null) texSurface.release();
            texSurface = null;
            egl.release(pbuffer);
            egl.release();
        });
        thread.quitSafely();
    }
}
