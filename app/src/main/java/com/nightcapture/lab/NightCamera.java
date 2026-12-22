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
 * video never reconfigures the camera.
 *
 * Exposure: the camera's own AE meters the scene for the first frames, then
 * ExposurePlanner takes over in manual mode and shortens the exposure while the
 * phone moves (sharp frames) and lengthens it when still (less noise). Falls
 * back to the camera's AE when manual sensor control is not offered.
 */
final class NightCamera {
    interface Callback {
        void onCameraReady();
        void onCameraError(String message);
        void onCaptureInfo(int iso, double exposureMs, int afState);
    }

    /** Live measurements used by the exposure loop (read from the camera thread). */
    interface Scene {
        /** Mean luma of the unprocessed camera frame, gamma 0..1, or -1 if unknown. */
        float meanGamma();
        /** Image speed on the sensor in video pixels per second. */
        float motionPxPerSecond();
        /** Acceptable motion blur in video pixels. */
        float blurBudgetPx();
    }

    private static final int METER_FRAMES = 20, UPDATE_EVERY = 3;

    static final Size BUFFER = new Size(1280, 720);

    private final CameraManager manager;
    private final Handler handler;
    private final Callback callback;
    private final Scene scene;
    private ExposurePlanner planner;
    private boolean manual = false;
    private long frameCount = 0;
    private long requestedExposureNs = -1;
    private int requestedIso = -1;
    private int lastIso = -1;
    private long lastExposureNs = -1;
    private CameraDevice device;
    private CameraCaptureSession session;
    private CameraCharacteristics characteristics;
    private Surface surface;
    private String id;
    private int fps = 24;
    private boolean torch = false;
    private long lastInfoMs = 0;
    private volatile boolean closed = true;

    NightCamera(Context context, Handler handler, Callback callback, Scene scene) {
        this.manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        this.handler = handler;
        this.callback = callback;
        this.scene = scene;
    }

    boolean manualExposure() { return manual; }

    /** Video pixels per degree of rotation, from the lens and sensor size (horizontal of the 1280 px frame). */
    float pixelsPerDegree() {
        try {
            float[] f = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            android.util.SizeF sensor = characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            if (f != null && f.length > 0 && sensor != null) {
                double fov = Math.toDegrees(2 * Math.atan(sensor.getWidth() / (2.0 * f[0])));
                return (float) (BUFFER.getWidth() / fov);
            }
        } catch (Exception ignored) { }
        return 19f;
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
                manual = false;
                frameCount = 0;
                planner = null;
                if (has(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES,
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)) {
                    Range<Integer> isoRange = characteristics.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
                    Range<Long> expRange = characteristics.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
                    if (isoRange != null && expRange != null)
                        planner = new ExposurePlanner(Math.max(100, isoRange.getLower()),
                                Math.min(12800, isoRange.getUpper()), expRange.getLower(), expRange.getUpper());
                }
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

    int lastIso() { return lastIso; }
    long lastExposureNs() { return lastExposureNs; }
    void setTorch(boolean value) { handler.post(() -> { torch = value; applyRequest(); }); }

    private void applyRequest() {
        if (session == null || device == null) return;
        try {
            CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            b.addTarget(surface);
            b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
            b.set(CaptureRequest.FLASH_MODE, torch && hasFlash()
                    ? CameraMetadata.FLASH_MODE_TORCH : CameraMetadata.FLASH_MODE_OFF);
            if (manual && requestedExposureNs > 0) {
                b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF);
                b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, requestedExposureNs);
                b.set(CaptureRequest.SENSOR_SENSITIVITY, requestedIso);
                b.set(CaptureRequest.SENSOR_FRAME_DURATION, 1_000_000_000L / fps);
            } else {
                b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
                Range<Integer> range = fpsRange(fps);
                if (range != null) b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range);
            }
            if (has(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO))
                b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
            if (has(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES, CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_AUTO))
                b.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_AUTO);
            // The camera's own fast noise reduction stays on; ours works on top of it across frames.
            if (has(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES, CameraMetadata.NOISE_REDUCTION_MODE_FAST))
                b.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_FAST);
            session.setRepeatingRequest(b.build(), captureCallback, handler);
        } catch (Exception e) {
            callback.onCameraError("Configurar captura: " + e.getMessage());
        }
    }

    private final CameraCaptureSession.CaptureCallback captureCallback = new CameraCaptureSession.CaptureCallback() {
        @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult x) {
            Integer iso = x.get(CaptureResult.SENSOR_SENSITIVITY);
            Long exp = x.get(CaptureResult.SENSOR_EXPOSURE_TIME);
            if (iso != null) lastIso = iso;
            if (exp != null) lastExposureNs = exp;
            frameCount++;
            runExposureLoop(x);
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - lastInfoMs < 500) return;
            lastInfoMs = now;
            Integer af = x.get(CaptureResult.CONTROL_AF_STATE);
            callback.onCaptureInfo(iso == null ? -1 : iso, exp == null ? -1 : exp / 1e6, af == null ? -1 : af);
        }
    };

    private void runExposureLoop(TotalCaptureResult x) {
        if (planner == null || closed) return;
        if (!manual) {
            if (frameCount < METER_FRAMES || lastExposureNs <= 0 || lastIso <= 0) return;
            Integer flicker = x.get(CaptureResult.STATISTICS_SCENE_FLICKER);
            if (flicker != null && flicker == CameraMetadata.STATISTICS_SCENE_FLICKER_50HZ) planner.setMainsHz(50);
            planner.seed(lastExposureNs, lastIso);
            manual = true;
        } else if (frameCount % UPDATE_EVERY != 0) return;
        ExposurePlanner.Plan p = planner.update(scene.meanGamma(), scene.motionPxPerSecond(),
                scene.blurBudgetPx(), 1_000_000_000L / fps);
        boolean changed = requestedExposureNs <= 0
                || Math.abs(p.exposureNs - requestedExposureNs) > requestedExposureNs * 0.02
                || Math.abs(p.iso - requestedIso) > requestedIso * 0.03;
        if (!changed) return;
        requestedExposureNs = p.exposureNs;
        requestedIso = p.iso;
        applyRequest();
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
        manual = false;
        requestedExposureNs = -1;
        handler.post(() -> {
            try { if (session != null) session.close(); } catch (Exception ignored) { }
            session = null;
            try { if (device != null) device.close(); } catch (Exception ignored) { }
            device = null;
            if (surface != null) { surface.release(); surface = null; }
        });
    }
}
