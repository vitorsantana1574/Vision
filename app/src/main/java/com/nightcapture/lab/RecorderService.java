package com.nightcapture.lab;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.VolumeProvider;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.OrientationEventListener;
import android.view.Surface;
import org.json.JSONObject;

/**
 * Owns the camera, the recorder and the preview, so a recording keeps going
 * with the screen off or another app in front (foreground service of type
 * camera, started while the app is visible, as Android 14+ requires).
 *
 * "Pronto" mode keeps the service and the camera alive after leaving the app,
 * so the volume-down key (through a MediaSession) or the notification can
 * start a recording later. Whether the volume key reaches the app with the
 * screen off depends on the phone; every key press is logged for the report.
 */
public final class RecorderService extends Service implements CaptureEngine.Listener, SensorEventListener {
    static final String ACTION_FOREGROUND = "com.nightcapture.lab.FOREGROUND";
    static final String ACTION_TOGGLE = "com.nightcapture.lab.TOGGLE";
    static final String ACTION_DISARM = "com.nightcapture.lab.DISARM";
    private static final String CHANNEL = "gravacao";
    private static final int NOTIFICATION_ID = 7;
    private static final long MIN_FREE_START = 400L << 20, MIN_FREE_KEEP = 150L << 20;

    interface Ui {
        void onServiceState();
        void onInfo(int iso, double exposureMs, boolean manual, float fps, int shake);
        void onMessage(String text);
    }

    final class LocalBinder extends Binder { RecorderService service() { return RecorderService.this; } }

    private final IBinder binder = new LocalBinder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread camThread;
    private Handler cam;
    private CaptureEngine engine;
    private PreviewBlitter blitter;
    private ReportStore store;
    private SharedPreferences prefs;
    private Ui ui;

    private volatile boolean recording = false, cameraOpen = false;
    private boolean armed = false, visible = false, foreground = false, screenOn = true;
    private long recordStartMs = 0, lastToggleMs = 0;
    private String recordSource = "";
    private int thermalStart = 0;

    private SensorManager sensors;
    private final ShakeMeter shake = new ShakeMeter();
    private int shakeLevel = 0;
    private OrientationEventListener orientation;
    private int deviceDegrees = 0;
    private MediaSession mediaSession;
    private PowerManager power;
    private PowerManager.WakeLock wakeLock;
    private final PowerManager.OnThermalStatusChangedListener thermal = this::onThermal;

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            screenOn = Intent.ACTION_SCREEN_ON.equals(i.getAction());
            cam.post(() -> engine.setScreenOn(screenOn));
            if (recording || armed) store.event(screenOn ? "screen_on" : "screen_off", recording ? "recording" : "armed");
        }
    };

    // ---------------------------------------------------------------- lifecycle

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("vision", MODE_PRIVATE);
        store = ReportStore.get(this);
        power = (PowerManager) getSystemService(POWER_SERVICE);
        camThread = new HandlerThread("vision-camera");
        camThread.start();
        cam = new Handler(camThread.getLooper());
        blitter = new PreviewBlitter(1280, 720);
        engine = new CaptureEngine(this, cam, blitter.surface(), this);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        orientation = new OrientationEventListener(this) {
            @Override public void onOrientationChanged(int deg) {
                if (deg != ORIENTATION_UNKNOWN) deviceDegrees = ((deg + 45) / 90 * 90) % 360;
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenReceiver, f);
        if (power != null) power.addThermalStatusListener(getMainExecutor(), thermal);
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Gravação", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Mostra quando o Vision está pronto ou gravando");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    @Override public IBinder onBind(Intent intent) { return binder; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_FOREGROUND.equals(action)) enterForeground();
        else if (ACTION_TOGGLE.equals(action)) {
            if (!foreground) enterForeground();
            toggleRecording("notificacao");
        } else if (ACTION_DISARM.equals(action)) {
            if (recording) stopRecording("notificacao");
            setArmed(false);
        }
        if (!foreground && !visible && !recording) stopSelf();
        return START_NOT_STICKY;
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        if (!recording && !armed) shutdown();
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        if (recording) stopRecording("service_destroyed");
        releaseMediaSession();
        unregisterReceiver(screenReceiver);
        if (power != null) power.removeThermalStatusListener(thermal);
        sensors.unregisterListener(this);
        orientation.disable();
        cam.post(() -> engine.close());
        blitter.release();
        camThread.quitSafely();
        releaseWakeLock();
        super.onDestroy();
    }

    private void shutdown() {
        cam.post(() -> engine.close());
        cameraOpen = false;
        sensors.unregisterListener(this);
        orientation.disable();
        leaveForeground();
        stopSelf();
    }

    // ---------------------------------------------------------------- called by the activity

    void attach(Ui u) { ui = u; }
    void detach(Ui u) { if (ui == u) ui = null; }
    boolean isRecording() { return recording; }
    boolean isArmed() { return armed; }
    boolean isCameraOpen() { return cameraOpen; }
    long recordStartMs() { return recordStartMs; }
    int reportCount() { return store.sessionCount(); }
    boolean hasFlash() { return engine.hasFlash(); }
    void setPreviewWindow(Surface s, int w, int h) { blitter.setWindow(s, w, h); }
    void clearPreviewWindow() { blitter.clearWindow(); }
    void setPreviewDrawing(boolean on) { blitter.setDrawEnabled(on); }

    /** The app came to the front (true) or left it (false). */
    void setVisible(boolean value) {
        visible = value;
        if (value) {
            ensureCamera();
        } else if (!recording && !armed) {
            // Nothing to do in the background: free the camera.
            cam.post(() -> engine.close());
            cameraOpen = false;
            sensors.unregisterListener(this);
            orientation.disable();
            leaveForeground();
        }
    }

    private void ensureCamera() {
        Sensor rv = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        Sensor acc = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        sensors.unregisterListener(this);
        if (rv != null) sensors.registerListener(this, rv, SensorManager.SENSOR_DELAY_GAME);
        if (acc != null) sensors.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
        orientation.enable();
        CaptureEngine.Settings s = readSettings();
        cam.post(() -> engine.open(s));
    }

    void reloadSettings() {
        CaptureEngine.Settings s = readSettings();
        cam.post(() -> engine.updateSettings(s));
    }

    CaptureEngine.Settings readSettings() {
        CaptureEngine.Settings s = new CaptureEngine.Settings();
        s.fps = prefs.getInt("fps", 24);
        s.fullHd = prefs.getBoolean("fullHd", true);
        s.audio = prefs.getBoolean("audio", true)
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        s.brighten = prefs.getInt("brighten", 1);
        s.noise = prefs.getInt("noise", 1);
        s.motionSharp = prefs.getBoolean("motionSharp", true);
        s.torch = prefs.getBoolean("torchOn", false);
        return s;
    }

    void setArmed(boolean value) {
        if (armed == value) return;
        armed = value;
        store.event("armed", String.valueOf(value));
        if (value) { goForeground(); ensureCamera(); }
        else if (!recording) {
            if (visible) leaveForeground(); else shutdown();
        } else updateNotification();
        notifyUi();
    }

    /** Called from the activity's volume key, the record button, the notification or the media session. */
    void toggleRecording(String source) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastToggleMs < 900) { store.event("toggle_ignored", source); return; }
        lastToggleMs = now;
        if (recording) stopRecording(source); else startRecording(source);
    }

    private void startRecording(String source) {
        if (!visible && !foreground) {
            store.event("start_refused", source + " app_not_visible");
            return;
        }
        if (freeBytes() < MIN_FREE_START) { message("Pouco espaço livre no celular para gravar."); return; }
        if (!cameraOpen && !visible && !armed) { store.event("start_refused", source + " camera_closed"); return; }
        goForeground();
        recording = true;
        recordSource = source;
        recordStartMs = SystemClock.elapsedRealtime();
        thermalStart = power == null ? -1 : power.getCurrentThermalStatus();
        acquireWakeLock();
        CaptureEngine.Settings s = readSettings();
        int hint = (90 + deviceDegrees) % 360;
        store.event("record_request", source + " screen=" + (screenOn ? "on" : "off"));
        cam.post(() -> engine.startRecording(s, hint, source));
        main.postDelayed(storageCheck, 10_000);
        updateNotification();
        notifyUi();
    }

    void stopRecording(String source) {
        if (!recording) return;
        store.event("stop_request", source + " screen=" + (screenOn ? "on" : "off"));
        cam.post(() -> engine.stopRecording(source));
    }

    void setTorch(boolean on) {
        prefs.edit().putBoolean("torchOn", on).apply();
        reloadSettings();
    }

    // ---------------------------------------------------------------- foreground / notification

    private void goForeground() {
        if (foreground) { updateNotification(); return; }
        startForegroundService(new Intent(this, RecorderService.class).setAction(ACTION_FOREGROUND));
        enterForeground();
    }

    private void enterForeground() {
        int types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        try {
            startForeground(NOTIFICATION_ID, buildNotification(), types);
            foreground = true;
            setupMediaSession();
            store.event("foreground", "ok");
        } catch (Exception e) {
            store.event("foreground_refused", String.valueOf(e.getMessage()));
            message("O Android não deixou o Vision continuar em segundo plano.");
        }
    }

    private void leaveForeground() {
        if (!foreground) return;
        releaseMediaSession();
        stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
    }

    private Notification buildNotification() {
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent toggle = PendingIntent.getService(this, 2,
                new Intent(this, RecorderService.class).setAction(ACTION_TOGGLE), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent disarm = PendingIntent.getService(this, 3,
                new Intent(this, RecorderService.class).setAction(ACTION_DISARM), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle(recording ? "Vision gravando" : "Vision pronto")
                .setContentText(recording ? "Toque em Parar ou aperte o volume para baixo"
                        : "Aperte o volume para baixo ou toque em Gravar")
                .setOngoing(true)
                .setContentIntent(open)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(new Notification.Action.Builder(null, recording ? "Parar" : "Gravar", toggle).build());
        if (recording) b.setUsesChronometer(true).setWhen(System.currentTimeMillis() - (SystemClock.elapsedRealtime() - recordStartMs));
        b.addAction(new Notification.Action.Builder(null, "Desligar", disarm).build());
        return b.build();
    }

    private void updateNotification() {
        if (foreground) getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, buildNotification());
    }

    // ---------------------------------------------------------------- volume key outside the app

    private void setupMediaSession() {
        if (mediaSession != null) return;
        mediaSession = new MediaSession(this, "VisionVolume");
        mediaSession.setPlaybackState(new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .setActions(PlaybackState.ACTION_PLAY_PAUSE).build());
        mediaSession.setPlaybackToRemote(new VolumeProvider(VolumeProvider.VOLUME_CONTROL_RELATIVE, 100, 50) {
            @Override public void onAdjustVolume(int direction) {
                if (direction == 0) return;
                main.post(() -> onServiceVolumeKey(direction));
            }
        });
        mediaSession.setActive(true);
    }

    private void onServiceVolumeKey(int direction) {
        boolean enabled = prefs.getBoolean("volumeKey", true);
        store.event("volume_key_service", (direction < 0 ? "down" : "up") + " screen=" + (screenOn ? "on" : "off")
                + " visible=" + visible + " enabled=" + enabled);
        if (enabled && direction < 0) toggleRecording(screenOn ? "volume_fora_do_app" : "volume_tela_apagada");
    }

    private void releaseMediaSession() {
        if (mediaSession == null) return;
        mediaSession.setActive(false);
        mediaSession.release();
        mediaSession = null;
    }

    // ---------------------------------------------------------------- engine callbacks (camera thread)

    @Override public void onCameraOpened(boolean ok, String error) {
        main.post(() -> {
            cameraOpen = ok;
            if (!ok) { store.event("camera_open_failed", String.valueOf(error)); message("Câmera indisponível: " + error); }
            notifyUi();
        });
    }

    @Override public void onInfo(int iso, double exposureMs, boolean manual, float fps) {
        main.post(() -> { if (ui != null) ui.onInfo(iso, exposureMs, manual, fps, shakeLevel); });
    }

    @Override public void onRecordingStarted(String firstFile) {
        main.post(() -> {
            store.event("record_started", firstFile + " by=" + recordSource);
            vibrate(1);
            notifyUi();
        });
    }

    @Override public void onRecordingStopped(JSONObject session, boolean ok) {
        main.post(() -> {
            boolean wasRecording = recording;
            recording = false;
            main.removeCallbacks(storageCheck);
            releaseWakeLock();
            if (session != null) {
                try {
                    session.put("thermalStart", thermalStart);
                    session.put("thermalEnd", power == null ? -1 : power.getCurrentThermalStatus());
                } catch (Exception ignored) { }
                store.addSession(session);
            }
            if (wasRecording) vibrate(2);
            message(ok ? "Vídeo salvo na Galeria (Movies/Vision)." : "A gravação falhou e foi descartada.");
            if (!armed) { if (visible) leaveForeground(); else shutdown(); }
            else updateNotification();
            notifyUi();
        });
    }

    @Override public void onEvent(String type, String detail) { main.post(() -> store.event(type, detail)); }

    // ---------------------------------------------------------------- sensors, safety

    @Override public void onSensorChanged(SensorEvent e) {
        int level;
        if (e.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            float[] r = new float[9];
            SensorManager.getRotationMatrixFromVector(r, e.values);
            level = shake.onRotation(r, e.timestamp);
        } else level = shake.onAcceleration(e.values[0], e.values[1], e.values[2], e.timestamp);
        if (level != shakeLevel) {
            shakeLevel = level;
            cam.post(() -> engine.setShakeLevel(level));
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private void onThermal(int status) {
        if (recording || armed) store.event("thermal", String.valueOf(status));
        if (status >= PowerManager.THERMAL_STATUS_CRITICAL && recording) {
            stopRecording("thermal");
            message("O celular esquentou demais: a gravação foi encerrada e salva.");
        }
    }

    private final Runnable storageCheck = new Runnable() {
        @Override public void run() {
            if (!recording) return;
            if (freeBytes() < MIN_FREE_KEEP) {
                stopRecording("storage");
                message("Espaço acabando: a gravação foi encerrada e salva.");
                return;
            }
            main.postDelayed(this, 10_000);
        }
    };

    private long freeBytes() {
        try { return new StatFs(Environment.getExternalStorageDirectory().getPath()).getAvailableBytes(); }
        catch (Exception e) { return Long.MAX_VALUE; }
    }

    private void acquireWakeLock() {
        if (power == null || wakeLock != null) return;
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Vision:gravacao");
        wakeLock.acquire(6 * 60 * 60 * 1000L);
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
    }

    private void vibrate(int pulses) {
        if (!prefs.getBoolean("vibrate", true)) return;
        Vibrator v = getSystemService(Vibrator.class);
        if (v == null || !v.hasVibrator()) return;
        v.vibrate(pulses == 1 ? VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE)
                : VibrationEffect.createWaveform(new long[]{0, 90, 120, 90}, -1));
    }

    private void message(String text) {
        main.post(() -> {
            if (ui != null) ui.onMessage(text);
            else if (foreground) updateNotification();
        });
    }

    private void notifyUi() {
        main.post(() -> { if (ui != null) ui.onServiceState(); });
    }
}
