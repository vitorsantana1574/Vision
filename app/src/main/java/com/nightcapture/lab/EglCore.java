package com.nightcapture.lab;

import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.view.Surface;

/** Minimal EGL 1.4 / OpenGL ES 3 context whose surfaces can feed MediaCodec. */
final class EglCore {
    private static final int EGL_RECORDABLE_ANDROID = 0x3142;
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLConfig config;

    EglCore() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (display == EGL14.EGL_NO_DISPLAY) throw new IllegalStateException("EGL sem display");
        int[] version = new int[2];
        if (!EGL14.eglInitialize(display, version, 0, version, 1))
            throw new IllegalStateException("EGL não inicializou");
        int[] attribs = {
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1];
        int[] num = new int[1];
        if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0) || num[0] == 0)
            throw new IllegalStateException("Sem configuração EGL ES3 gravável");
        config = configs[0];
        int[] ctx = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE};
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctx, 0);
        if (context == EGL14.EGL_NO_CONTEXT) throw new IllegalStateException("Sem contexto OpenGL ES 3");
    }

    EGLSurface windowSurface(Surface surface) {
        EGLSurface s = EGL14.eglCreateWindowSurface(display, config, surface, new int[]{EGL14.EGL_NONE}, 0);
        if (s == null || s == EGL14.EGL_NO_SURFACE) throw new IllegalStateException("Falha EGL window surface");
        return s;
    }

    EGLSurface pbuffer(int w, int h) {
        EGLSurface s = EGL14.eglCreatePbufferSurface(display, config,
                new int[]{EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE}, 0);
        if (s == null || s == EGL14.EGL_NO_SURFACE) throw new IllegalStateException("Falha EGL pbuffer");
        return s;
    }

    void makeCurrent(EGLSurface s) {
        if (!EGL14.eglMakeCurrent(display, s, s, context))
            throw new IllegalStateException("eglMakeCurrent falhou: " + EGL14.eglGetError());
    }

    boolean swap(EGLSurface s) { return EGL14.eglSwapBuffers(display, s); }

    void presentationTime(EGLSurface s, long ns) { EGLExt.eglPresentationTimeANDROID(display, s, ns); }

    void release(EGLSurface s) {
        if (s != null && s != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, s);
    }

    void release() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroyContext(display, context);
            EGL14.eglReleaseThread();
            EGL14.eglTerminate(display);
        }
        display = EGL14.EGL_NO_DISPLAY;
        context = EGL14.EGL_NO_CONTEXT;
    }
}
