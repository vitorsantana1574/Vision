package com.nightcapture.lab;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.TonemapCurve;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Range;
import android.view.Surface;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

/**
 * Hardware recording path (since 0.8): camera -> MediaRecorder surface ->
 * hardware H.264 encoder. The app never touches a video frame, so the frame
 * rate does not depend on the GPU or CPU (the Lab 0.5 path, measured at a
 * steady 24 FPS on the Redmi 15C). Image quality comes from the camera chip:
 * its noise reduction, optional MediaTek 3DNR key, a "Clarear" tone curve and
 * a shorter exposure while the phone moves.
 *
 * All methods run on the camera thread given in the constructor.
 */
final class CaptureEngine {
    interface Listener {
        void onCameraOpened(boolean ok, String error);
        void onInfo(int iso, double exposureMs, boolean manual, float fps);
        void onRecordingStarted(String firstFile);
        void onRecordingStopped(JSONObject session, boolean ok);
        void onEvent(String type, String detail);
    }

    static final class Settings {
        int fps = 24;
        boolean fullHd = true;
        boolean audio = true;
        int brighten = 1;      // 0 off, 1 leve, 2 forte (tone curve in the camera chip)
        int noise = 1;         // 0 padrão (FAST), 1 alta qualidade, 2 alta + 3DNR MediaTek
        boolean motionSharp = true;
        boolean torch = false;

        Settings copy() {
            Settings s = new Settings();
            s.fps = fps; s.fullHd = fullHd; s.audio = audio; s.brighten = brighten;
            s.noise = noise; s.motionSharp = motionSharp; s.torch = torch;
            return s;
        }

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("fps", fps);
            o.put("resolution", fullHd ? "1920x1080" : "1280x720");
            o.put("audio", audio);
            o.put("brighten", brighten);
            o.put("noiseReduction", noise == 0 ? "fast" : noise == 1 ? "high_quality" : "high_quality+mtk3dnr");
            o.put("motionSharp", motionSharp);
            o.put("torch", torch);
            return o;
        }
    }

    private static final long PART_BYTES = 1_500_000_000L; // a new file about every 10-12 min
    private static final String KEY_3DNR = "com.mediatek.nrfeature.3dnrmode";

    private final Context context;
    private final Handler handler;
    private final Executor executor;
    private final Surface preview;
    private final Listener listener;
    private final CameraManager manager;

    private Settings settings = new Settings();
    private String cameraId;
    private CameraCharacteristics chars;
    private CameraDevice device;
    private CameraCaptureSession session;
    private boolean opening = false, closed = true;

    // Exposure
    private int shakeLevel = 0, mainsHz = 60, isoMin = 100, isoMax = 12800;
    private long aeExposureNs = -1;
    private int aeIso = -1;
    private ExposureCap.Plan plan = new ExposureCap.Plan();

    // Vendor / tone curve support
    private CaptureRequest.Key<Object> vendor3dnr;
    private CaptureResult.Key<Object> vendor3dnrResult;
    private Object vendor3dnrValue;
    private String vendor3dnrStatus = "not_tried";
    private boolean curveSupported = false;
    private int curvePoints = 64;
    private String tonemapStatus = "off";

    // Recording
    private MediaRecorder recorder;
    private boolean recording = false, starting = false;
    private final List<Part> parts = new ArrayList<>();
    private Part pendingPart;
    private String stamp;
    private String startedBy = "";
    private long recordStartMs;
    private JSONObject recordSettings;
    private int orientationHint = 90;

    // Live metrics
    private long lastInfoMs = 0, fpsFrames = 0, fpsSinceMs = 0;
    private float liveFps = 0;
    private int lastIso = -1;
    private long lastExposure = -1;
    private boolean screenOn = true;
    private final Stats stats = new Stats();

    private static final class Part {
        Uri uri;
        ParcelFileDescriptor pfd;
        String name;
    }

    private static final class Stats {
        long frames, firstTs, lastTs, maxGapNs, gapsOver, offFrames, offNs, manualFrames;
        long shake1, shake2;
        double sumIso, sumExp;
        String nr3dnrResult = null;
        void reset() {
            frames = firstTs = lastTs = maxGapNs = gapsOver = offFrames = offNs = manualFrames = shake1 = shake2 = 0;
            sumIso = sumExp = 0;
            nr3dnrResult = null;
        }
    }

    CaptureEngine(Context context, Handler handler, Surface preview, Listener listener) {
        this.context = context;
        this.handler = handler;
        this.executor = handler::post;
        this.preview = preview;
        this.listener = listener;
        this.manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
    }

    boolean isOpen() { return device != null; }
    boolean isRecording() { return recording || starting; }
    long recordStartMs() { return recordStartMs; }
    boolean hasFlash() {
        Boolean f = chars == null ? null : chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
        return f != null && f;
    }

    // ---------------------------------------------------------------- camera

    void open(Settings s) {
        settings = s.copy();
        closed = false;
        if (device != null || opening) return;
        try {
            cameraId = null;
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) { cameraId = id; chars = c; break; }
            }
            if (cameraId == null) { listener.onCameraOpened(false, "Câmera traseira não encontrada"); return; }
            inspectCapabilities();
            opening = true;
            manager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) {
                    opening = false;
                    if (closed) { d.close(); return; }
                    device = d;
                    listener.onCameraOpened(true, null);
                    startPreviewSession();
                }
                @Override public void onDisconnected(CameraDevice d) {
                    opening = false;
                    listener.onEvent("camera_disconnected", "");
                    if (recording) stopRecording("camera_disconnected");
                    d.close();
                    device = null;
                    session = null;
                }
                @Override public void onError(CameraDevice d, int error) {
                    opening = false;
                    listener.onEvent("camera_error", String.valueOf(error));
                    if (recording) stopRecording("camera_error");
                    d.close();
                    device = null;
                    session = null;
                    listener.onCameraOpened(false, "Erro da câmera " + error);
                }
            }, handler);
        } catch (SecurityException | CameraAccessException e) {
            opening = false;
            listener.onCameraOpened(false, e.getMessage());
        }
    }

    void close() {
        closed = true;
        if (recording || starting) stopRecording("camera_closed");
        if (session != null) { try { session.close(); } catch (Exception ignored) { } session = null; }
        if (device != null) { device.close(); device = null; }
    }

    private void inspectCapabilities() {
        Range<Integer> isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
        if (isoRange != null) { isoMin = Math.max(50, isoRange.getLower()); isoMax = Math.min(12800, isoRange.getUpper()); }
        int[] tm = chars.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES);
        curveSupported = contains(tm, CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE);
        Integer maxPts = chars.get(CameraCharacteristics.TONEMAP_MAX_CURVE_POINTS);
        if (maxPts != null) curvePoints = Math.max(2, Math.min(64, maxPts));
        vendor3dnr = null;
        vendor3dnrResult = null;
        for (CaptureRequest.Key<?> k : chars.getAvailableCaptureRequestKeys())
            if (KEY_3DNR.equals(k.getName())) { @SuppressWarnings("unchecked") CaptureRequest.Key<Object> o = (CaptureRequest.Key<Object>) k; vendor3dnr = o; }
        for (CaptureResult.Key<?> k : chars.getAvailableCaptureResultKeys())
            if (KEY_3DNR.equals(k.getName())) { @SuppressWarnings("unchecked") CaptureResult.Key<Object> o = (CaptureResult.Key<Object>) k; vendor3dnrResult = o; }
        vendor3dnrStatus = vendor3dnr == null ? "key_not_listed" : "listed";
        vendor3dnrValue = null;
    }

    private static boolean contains(int[] a, int v) {
        if (a == null) return false;
        for (int x : a) if (x == v) return true;
        return false;
    }

    private void startPreviewSession() { configure(null, null); }

    /** (Re)creates the session with the preview and, when recording, the encoder surface. */
    private void configure(Surface recorderSurface, Runnable onReady) {
        if (device == null) return;
        if (session != null) { try { session.close(); } catch (Exception ignored) { } session = null; }
        List<OutputConfiguration> outs = new ArrayList<>();
        outs.add(new OutputConfiguration(preview));
        if (recorderSurface != null) outs.add(new OutputConfiguration(recorderSurface));
        SessionConfiguration config = new SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outs, executor,
                new CameraCaptureSession.StateCallback() {
                    @Override public void onConfigured(CameraCaptureSession s) {
                        if (device == null || closed) { s.close(); return; }
                        session = s;
                        applyRequest();
                        if (onReady != null) onReady.run();
                    }
                    @Override public void onConfigureFailed(CameraCaptureSession s) {
                        listener.onEvent("session_failed", recorderSurface == null ? "preview" : "record");
                        if (recorderSurface != null) failStart("A câmera recusou a configuração de gravação");
                    }
                });
        try {
            CaptureRequest.Builder params = baseRequest(recorderSurface != null);
            if (params != null) config.setSessionParameters(params.build());
            device.createCaptureSession(config);
        } catch (Exception e) {
            listener.onEvent("session_exception", String.valueOf(e.getMessage()));
            if (recorderSurface != null) failStart("Erro ao configurar a câmera: " + e.getMessage());
        }
    }

    private CaptureRequest.Builder baseRequest(boolean withRecorder) {
        if (device == null) return null;
        try {
            CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            b.addTarget(preview);
            if (withRecorder && recorder != null) b.addTarget(recorder.getSurface());
            b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
            b.set(CaptureRequest.CONTROL_CAPTURE_INTENT, CameraMetadata.CONTROL_CAPTURE_INTENT_VIDEO_RECORD);
            int[] af = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            if (contains(af, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO))
                b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
            b.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_AUTO);
            b.set(CaptureRequest.FLASH_MODE, settings.torch && hasFlash()
                    ? CameraMetadata.FLASH_MODE_TORCH : CameraMetadata.FLASH_MODE_OFF);

            if (plan.manual && settings.motionSharp) {
                b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF);
                b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, plan.exposureNs);
                b.set(CaptureRequest.SENSOR_SENSITIVITY, plan.iso);
                b.set(CaptureRequest.SENSOR_FRAME_DURATION, 1_000_000_000L / settings.fps);
            } else {
                b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
            }
            b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, new Range<>(settings.fps, settings.fps));

            int[] nr = chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES);
            int nrMode = settings.noise == 0 ? CameraMetadata.NOISE_REDUCTION_MODE_FAST : CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY;
            if (contains(nr, nrMode)) b.set(CaptureRequest.NOISE_REDUCTION_MODE, nrMode);
            if (settings.noise == 2) set3dnr(b);

            if (settings.brighten > 0 && curveSupported) {
                float[] p = BrightCurve.points(settings.brighten, curvePoints);
                b.set(CaptureRequest.TONEMAP_MODE, CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE);
                b.set(CaptureRequest.TONEMAP_CURVE, new TonemapCurve(p, p, p));
                tonemapStatus = "curve_" + settings.brighten;
            } else {
                tonemapStatus = settings.brighten > 0 ? "curve_not_supported" : "off";
            }
            return b;
        } catch (Exception e) {
            listener.onEvent("request_error", String.valueOf(e.getMessage()));
            return null;
        }
    }

    /** The MediaTek key's data type is not documented: try int32, then byte. */
    private void set3dnr(CaptureRequest.Builder b) {
        if (vendor3dnr == null) return;
        if (vendor3dnrValue != null) { b.set(vendor3dnr, vendor3dnrValue); return; }
        Object[] candidates = {new int[]{1}, new byte[]{1}, 1};
        for (Object v : candidates) {
            try {
                b.set(vendor3dnr, v);
                vendor3dnrValue = v;
                vendor3dnrStatus = "set_" + v.getClass().getSimpleName();
                return;
            } catch (Exception ignored) { }
        }
        vendor3dnrStatus = "set_failed";
    }

    private void applyRequest() {
        if (session == null) return;
        CaptureRequest.Builder b = baseRequest(recording || starting);
        if (b == null) return;
        try {
            session.setRepeatingRequest(b.build(), callback, handler);
        } catch (Exception e) {
            listener.onEvent("repeat_error", String.valueOf(e.getMessage()));
            if (settings.noise == 2 && vendor3dnrValue != null) {
                // The vendor key may be rejected only at submit time: retry without it.
                vendor3dnrStatus = "rejected_on_submit";
                vendor3dnr = null;
                applyRequest();
            }
        }
    }

    void updateSettings(Settings s) {
        boolean wasManualAllowed = settings.motionSharp;
        settings = s.copy();
        if (!settings.motionSharp && wasManualAllowed) plan = new ExposureCap.Plan();
        applyRequest();
    }

    void setScreenOn(boolean on) { screenOn = on; }

    void setShakeLevel(int level) {
        if (level == shakeLevel) return;
        shakeLevel = level;
        replan();
    }

    private void replan() {
        if (!settings.motionSharp) return;
        ExposureCap.Plan p = ExposureCap.plan(aeExposureNs, aeIso, shakeLevel, mainsHz, isoMin, isoMax);
        boolean changed = p.manual != plan.manual || (p.manual && (p.exposureNs != plan.exposureNs || p.iso != plan.iso));
        if (!changed) return;
        plan = p;
        applyRequest();
    }

    private final CameraCaptureSession.CaptureCallback callback = new CameraCaptureSession.CaptureCallback() {
        @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult x) {
            Integer iso = x.get(CaptureResult.SENSOR_SENSITIVITY);
            Long exp = x.get(CaptureResult.SENSOR_EXPOSURE_TIME);
            Integer ae = x.get(CaptureResult.CONTROL_AE_MODE);
            if (iso != null) lastIso = iso;
            if (exp != null) lastExposure = exp;
            if (ae != null && ae != CameraMetadata.CONTROL_AE_MODE_OFF && iso != null && exp != null) {
                aeIso = iso;
                aeExposureNs = exp;
            }
            Integer flicker = x.get(CaptureResult.STATISTICS_SCENE_FLICKER);
            if (flicker != null && flicker == CameraMetadata.STATISTICS_SCENE_FLICKER_50HZ) mainsHz = 50;
            else if (flicker != null && flicker == CameraMetadata.STATISTICS_SCENE_FLICKER_60HZ) mainsHz = 60;

            long now = SystemClock.elapsedRealtime();
            fpsFrames++;
            if (fpsSinceMs == 0) fpsSinceMs = now;
            if (now - fpsSinceMs >= 1000) {
                liveFps = fpsFrames * 1000f / (now - fpsSinceMs);
                fpsFrames = 0;
                fpsSinceMs = now;
            }
            if (recording) record(x, iso, exp);
            if (now - lastInfoMs >= 500) {
                lastInfoMs = now;
                listener.onInfo(lastIso, lastExposure / 1e6, plan.manual && settings.motionSharp, liveFps);
            }
        }
    };

    private void record(TotalCaptureResult x, Integer iso, Long exp) {
        Long ts = x.get(CaptureResult.SENSOR_TIMESTAMP);
        if (ts == null) return;
        Stats st = stats;
        if (st.frames == 0) st.firstTs = ts;
        else {
            long gap = ts - st.lastTs;
            if (gap > st.maxGapNs) st.maxGapNs = gap;
            if (gap > 1_500_000_000L / settings.fps) st.gapsOver++;
            if (!screenOn) st.offNs += gap;
        }
        st.lastTs = ts;
        st.frames++;
        if (!screenOn) st.offFrames++;
        if (iso != null) st.sumIso += iso;
        if (exp != null) st.sumExp += exp / 1e6;
        if (plan.manual && settings.motionSharp) st.manualFrames++;
        if (shakeLevel == 1) st.shake1++;
        if (shakeLevel >= 2) st.shake2++;
        if (st.nr3dnrResult == null && vendor3dnrResult != null) {
            try { st.nr3dnrResult = String.valueOf(Diagnostic.readable(x.get(vendor3dnrResult))); }
            catch (Exception e) { st.nr3dnrResult = "unreadable"; }
        }
    }

    // ---------------------------------------------------------------- recording

    void startRecording(Settings s, int hint, String by) {
        if (recording || starting) return;
        if (device == null) { listener.onRecordingStopped(null, false); listener.onEvent("start_refused", "camera_closed"); return; }
        settings = s.copy();
        starting = true;
        startedBy = by;
        orientationHint = hint;
        stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        parts.clear();
        stats.reset();
        try {
            recordSettings = settings.json();
            Part first = newPart(1);
            parts.add(first);
            recorder = buildRecorder(first);
        } catch (Exception e) {
            listener.onEvent("recorder_error", String.valueOf(e.getMessage()));
            failStart("Não foi possível preparar a gravação: " + e.getMessage());
            return;
        }
        configure(recorder.getSurface(), () -> {
            try {
                recorder.start();
                recording = true;
                starting = false;
                recordStartMs = SystemClock.elapsedRealtime();
                listener.onRecordingStarted(parts.get(0).name);
            } catch (Exception e) {
                failStart("O gravador não iniciou: " + e.getMessage());
            }
        });
    }

    private MediaRecorder buildRecorder(Part part) throws Exception {
        MediaRecorder r = new MediaRecorder(context);
        if (settings.audio) r.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        r.setOutputFile(part.pfd.getFileDescriptor());
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        if (settings.fullHd) { r.setVideoSize(1920, 1080); r.setVideoEncodingBitRate(16_000_000); }
        else { r.setVideoSize(1280, 720); r.setVideoEncodingBitRate(10_000_000); }
        r.setVideoFrameRate(settings.fps);
        if (settings.audio) {
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioSamplingRate(48_000);
            r.setAudioEncodingBitRate(128_000);
            r.setAudioChannels(1);
        }
        r.setOrientationHint(orientationHint);
        r.setMaxFileSize(PART_BYTES);
        r.setOnInfoListener((mr, what, extra) -> handler.post(() -> onRecorderInfo(what)));
        r.setOnErrorListener((mr, what, extra) -> handler.post(() -> {
            listener.onEvent("recorder_error", what + "/" + extra);
            stopRecording("recorder_error");
        }));
        r.prepare();
        return r;
    }

    private void onRecorderInfo(int what) {
        if (!recording) return;
        try {
            if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_APPROACHING && pendingPart == null) {
                pendingPart = newPart(parts.size() + 1);
                recorder.setNextOutputFile(pendingPart.pfd.getFileDescriptor());
                listener.onEvent("next_part_ready", pendingPart.name);
            } else if (what == MediaRecorder.MEDIA_RECORDER_INFO_NEXT_OUTPUT_FILE_STARTED && pendingPart != null) {
                finishPart(parts.get(parts.size() - 1), true);
                parts.add(pendingPart);
                pendingPart = null;
                listener.onEvent("next_part_started", parts.get(parts.size() - 1).name);
            } else if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) {
                stopRecording("max_file_size");
            }
        } catch (Exception e) {
            listener.onEvent("part_error", String.valueOf(e.getMessage()));
        }
    }

    private Part newPart(int index) throws Exception {
        Part p = new Part();
        p.name = "Vision_" + stamp + (index > 1 ? "_parte" + index : "") + ".mp4";
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, p.name);
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Vision");
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        ContentResolver cr = context.getContentResolver();
        p.uri = cr.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
        if (p.uri == null) throw new IllegalStateException("Galeria indisponível");
        p.pfd = cr.openFileDescriptor(p.uri, "rw");
        if (p.pfd == null) throw new IllegalStateException("Arquivo indisponível");
        return p;
    }

    private void finishPart(Part p, boolean keep) {
        try { if (p.pfd != null) p.pfd.close(); } catch (Exception ignored) { }
        p.pfd = null;
        ContentResolver cr = context.getContentResolver();
        try {
            if (keep) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Video.Media.IS_PENDING, 0);
                cr.update(p.uri, v, null, null);
            } else cr.delete(p.uri, null, null);
        } catch (Exception ignored) { }
    }

    private void failStart(String message) {
        starting = false;
        recording = false;
        if (recorder != null) { try { recorder.release(); } catch (Exception ignored) { } recorder = null; }
        for (Part p : parts) finishPart(p, false);
        if (pendingPart != null) { finishPart(pendingPart, false); pendingPart = null; }
        parts.clear();
        listener.onEvent("start_failed", message);
        listener.onRecordingStopped(null, false);
        startPreviewSession();
    }

    void stopRecording(String reason) {
        if (starting && !recording) { failStart("cancelled:" + reason); return; }
        if (!recording) return;
        recording = false;
        long durationMs = SystemClock.elapsedRealtime() - recordStartMs;
        if (session != null) {
            try { session.stopRepeating(); session.abortCaptures(); } catch (Exception ignored) { }
        }
        boolean ok = true;
        try { recorder.stop(); } catch (RuntimeException e) { ok = false; listener.onEvent("stop_error", String.valueOf(e.getMessage())); }
        try { recorder.release(); } catch (Exception ignored) { }
        recorder = null;
        if (pendingPart != null) { finishPart(pendingPart, false); pendingPart = null; }
        final List<Part> done = new ArrayList<>(parts);
        for (Part p : done) finishPart(p, ok);
        parts.clear();
        if (!closed) startPreviewSession();

        final boolean success = ok;
        final JSONObject session = new JSONObject();
        try {
            JSONArray files = new JSONArray();
            for (Part p : done) files.put(p.name);
            session.put("files", files);
            session.put("ok", ok);
            session.put("stopReason", reason);
            session.put("startedBy", startedBy);
            session.put("durationMs", durationMs);
            session.put("settings", recordSettings);
            session.put("orientationHint", orientationHint);
            Stats st = stats;
            double span = st.frames > 1 ? (st.lastTs - st.firstTs) / 1e9 : 0;
            session.put("cameraFrames", st.frames);
            session.put("cameraFps", span > 0 ? (st.frames - 1) / span : 0);
            session.put("cameraMaxGapMs", st.maxGapNs / 1e6);
            session.put("cameraGapsOver1_5Frames", st.gapsOver);
            session.put("screenOffSeconds", st.offNs / 1e9);
            session.put("cameraFpsScreenOff", st.offNs > 0 ? st.offFrames / (st.offNs / 1e9) : JSONObject.NULL);
            session.put("meanIso", st.frames == 0 ? 0 : st.sumIso / st.frames);
            session.put("meanExposureMs", st.frames == 0 ? 0 : st.sumExp / st.frames);
            session.put("fractionShortExposure", st.frames == 0 ? 0 : (double) st.manualFrames / st.frames);
            session.put("fractionMovingSlow", st.frames == 0 ? 0 : (double) st.shake1 / st.frames);
            session.put("fractionMovingFast", st.frames == 0 ? 0 : (double) st.shake2 / st.frames);
            session.put("tonemap", tonemapStatus);
            session.put("mtk3dnrRequest", vendor3dnrStatus);
            session.put("mtk3dnrResult", st.nr3dnrResult == null ? JSONObject.NULL : st.nr3dnrResult);
            session.put("mainsHz", mainsHz);
        } catch (Exception ignored) { }
        // Count what really went into the files on another thread (reads the MP4 index).
        new Thread(() -> {
            try {
                JSONArray analysis = new JSONArray();
                long frames = 0; double seconds = 0, maxGap = 0; long gaps = 0;
                if (success) for (Part p : done) {
                    JSONObject a = analyze(p, settings.fps);
                    analysis.put(a);
                    frames += a.optLong("frames");
                    seconds += a.optDouble("seconds", 0);
                    maxGap = Math.max(maxGap, a.optDouble("maxGapMs", 0));
                    gaps += a.optLong("gapsOver1_5Frames");
                }
                session.put("fileAnalysis", analysis);
                session.put("fileFrames", frames);
                session.put("fileFps", seconds > 0 ? frames / seconds : 0);
                session.put("fileMaxGapMs", maxGap);
                session.put("fileGapsOver1_5Frames", gaps);
            } catch (Exception ignored) { }
            listener.onRecordingStopped(session, success);
        }, "vision-analyze").start();
    }

    private JSONObject analyze(Part p, int fps) {
        JSONObject a = new JSONObject();
        MediaExtractor ex = new MediaExtractor();
        try {
            a.put("file", p.name);
            ex.setDataSource(context, p.uri, null);
            int track = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) { track = i; break; }
            }
            if (track < 0) { a.put("error", "no_video_track"); return a; }
            MediaFormat f = ex.getTrackFormat(track);
            a.put("width", f.getInteger(MediaFormat.KEY_WIDTH));
            a.put("height", f.getInteger(MediaFormat.KEY_HEIGHT));
            ex.selectTrack(track);
            long[] times = new long[1024];
            int n = 0;
            while (true) {
                long t = ex.getSampleTime();
                if (t < 0) break;
                if (n == times.length) times = Arrays.copyOf(times, n * 2);
                times[n++] = t;
                if (!ex.advance()) break;
            }
            Arrays.sort(times, 0, n);
            long maxGap = 0, gaps = 0, limit = 1_500_000L / fps;
            for (int i = 1; i < n; i++) {
                long g = times[i] - times[i - 1];
                if (g > maxGap) maxGap = g;
                if (g > limit) gaps++;
            }
            double seconds = n > 1 ? (times[n - 1] - times[0]) / 1e6 + 1.0 / fps : 0;
            a.put("frames", n);
            a.put("seconds", seconds);
            a.put("fps", seconds > 0 ? n / seconds : 0);
            a.put("maxGapMs", maxGap / 1000.0);
            a.put("gapsOver1_5Frames", gaps);
        } catch (Exception e) {
            try { a.put("error", String.valueOf(e.getMessage())); } catch (Exception ignored) { }
        } finally {
            ex.release();
        }
        return a;
    }
}
