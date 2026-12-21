package com.nightcapture.lab;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.os.Handler;
import android.util.Range;
import android.util.Size;
import android.view.Surface;
import java.util.Collections;

/**
 * Back camera with one output (the renderer's SurfaceTexture). One repeating
 * TEMPLATE_RECORD request is used for preview and recording, so starting a
 * video never reconfigures the camera. Settings follow the Lab 0.4/0.5
 * measurements: automatic exposure with a fixed 24 FPS range (about 41.7 ms
 * per frame) or 30 FPS for fast movement, continuous video autofocus.
 */
final class NightCamera {
    interface Callback {
        void onCameraReady();
        void onCameraError(String message);
        void onCaptureInfo(int iso, double exposureMs, int afState);
    }

    static final Size BUFFER = new Size(1280, 720);

    private final CameraManager manager;
    private final Handler handler;
    private final Callback callback;
    private CameraDevice device;
    private CameraCaptureSession session;
    private CameraCharacteristics characteristics;
    private Surface surface;
    private String id;
    private int fps = 24;
    private boolean torch = false;
    private long lastInfoMs = 0;
    private volatile boolean closed = true;

    NightCamera(Context context, Handler handler, Callback callback) {
        this.manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        this.handler = handler;
        this.callback = callback;
    }

    /** Back camera with the largest pixel array (same rule as the Lab). */
    String findBackCamera() throws Exception {
        String best = null;
        long pixels = -1;
        for (String cid : manager.getCameraIdList()) {
            CameraCharacteristics c = manager.getCameraCharacteristics(cid);
            Integer facing = c.get(CameraCharacteristics.LENS_FACING);
            if (facing == null || facing != CameraCharacteristics.LENS_FACING_BACK) continue;
            Size s = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
            long p = s == null ? 0 : (long) s.getWidth() * s.getHeight();
            if (best == null || p > pixels) { best = cid; pixels = p; }
        }
        return best;
    }

    boolean hasFlash() {
        Boolean f = characteristics == null ? null : characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
        return f != null && f;
    }

    String cameraId() { return id; }

    @SuppressLint("MissingPermission")
    void open(SurfaceTexture texture, int fps, boolean torch) {
        handler.post(() -> {
            if (!closed) return;
            this.fps = fps;
            this.torch = torch;
            try {
                id = findBackCamera();
                if (id == null) { callback.onCameraError("Nenhuma câmera traseira encontrada."); return; }
                characteristics = manager.getCameraCharacteristics(id);
                texture.setDefaultBufferSize(BUFFER.getWidth(), BUFFER.getHeight());
                surface = new Surface(texture);
                closed = false;
                manager.openCamera(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice d) {
                        if (closed) { d.close(); return; }
                        device = d;
                        createSession();
                    }
                    @Override public void onDisconnected(CameraDevice d) {
                        d.close(); device = null;
                        callback.onCameraError("A câmera foi desconectada por outro app.");
                    }
                    @Override public void onError(CameraDevice d, int error) {
                        d.close(); device = null;
                        callback.onCameraError("Erro da câmera (" + error + "). Feche outros apps de câmera.");
                    }
                }, handler);
            } catch (Exception e) {
                callback.onCameraError("Não foi possível abrir a câmera: " + e.getMessage());
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void createSession() {
        try {
            device.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) {
                    if (closed || device == null) { s.close(); return; }
                    session = s;
                    applyRequest();
                    callback.onCameraReady();
                }
                @Override public void onConfigureFailed(CameraCaptureSession s) {
                    callback.onCameraError("A câmera recusou a configuração de vídeo.");
                }
            }, handler);
        } catch (Exception e) {
            callback.onCameraError("Sessão da câmera: " + e.getMessage());
        }
    }

    void setFps(int value) { handler.post(() -> { fps = value; applyRequest(); }); }
    void setTorch(boolean value) { handler.post(() -> { torch = value; applyRequest(); }); }

    private void applyRequest() {
        if (session == null || device == null) return;
        try {
            CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            b.addTarget(surface);
            b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
            b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
            b.set(CaptureRequest.FLASH_MODE, torch && hasFlash()
                    ? CameraMetadata.FLASH_MODE_TORCH : CameraMetadata.FLASH_MODE_OFF);
            Range<Integer> range = fpsRange(fps);
            if (range != null) b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range);
            if (has(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO))
                b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
            if (has(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES, CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_AUTO))
                b.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_AUTO);
            // The camera's own fast noise reduction stays on; ours works on top of it across frames.
            if (has(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES, CameraMetadata.NOISE_REDUCTION_MODE_FAST))
                b.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_FAST);
            session.setRepeatingRequest(b.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult x) {
                    long now = android.os.SystemClock.elapsedRealtime();
                    if (now - lastInfoMs < 500) return;
                    lastInfoMs = now;
                    Integer iso = x.get(CaptureResult.SENSOR_SENSITIVITY);
                    Long exp = x.get(CaptureResult.SENSOR_EXPOSURE_TIME);
                    Integer af = x.get(CaptureResult.CONTROL_AF_STATE);
                    callback.onCaptureInfo(iso == null ? -1 : iso, exp == null ? -1 : exp / 1e6, af == null ? -1 : af);
                }
            }, handler);
        } catch (Exception e) {
            callback.onCameraError("Configurar captura: " + e.getMessage());
        }
    }

    private Range<Integer> fpsRange(int target) {
        Range<Integer>[] ranges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        if (ranges == null) return null;
        for (Range<Integer> r : ranges) if (r.getLower() == target && r.getUpper() == target) return r;
        Range<Integer> best = null;
        for (Range<Integer> r : ranges)
            if (r.getUpper() == target && (best == null || r.getLower() > best.getLower())) best = r;
        return best;
    }

    private boolean has(CameraCharacteristics.Key<int[]> key, int value) {
        int[] v = characteristics == null ? null : characteristics.get(key);
        if (v != null) for (int x : v) if (x == value) return true;
        return false;
    }

    void close() {
        closed = true;
        handler.post(() -> {
            try { if (session != null) session.close(); } catch (Exception ignored) { }
            session = null;
            try { if (device != null) device.close(); } catch (Exception ignored) { }
            device = null;
            if (surface != null) { surface.release(); surface = null; }
        });
    }
}
