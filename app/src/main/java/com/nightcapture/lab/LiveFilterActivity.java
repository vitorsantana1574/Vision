package com.nightcapture.lab;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.SystemClock;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Vision 0.6/0.7 live filter (experimental since 0.8). Frames go
 * camera -> NightRenderer (GPU night processing) -> screen + MP4.
 * The original diagnostic Lab stays available from the menu.
 */
public final class LiveFilterActivity extends Activity
        implements NightRenderer.Listener, NightCamera.Callback, NightCamera.Scene, SensorEventListener {
    private static final int REQ_CAMERA = 201, REQ_EXPORT = 202;
    private static final int GREEN = 0xff7be0a6, AMBER = 0xffffc25c, RED = 0xffff5b5b, TEXT = 0xffe9eef4;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread cameraThread;
    private NightCamera camera;
    private NightRenderer renderer;
    private SurfaceTexture inputTexture;
    private SharedPreferences prefs;
    private PowerManager power;

    private SurfaceView preview;
    private TextView lightChip, hud, timer, compareLabel, hint;
    private Button[] levelButtons;
    private Button torchButton, fpsButton;
    private View recordInner;
    private FrameLayout recordButton;

    private int level, fps;
    private boolean torch = false, resumed = false, cameraOpen = false;

    private boolean recording = false, stopping = false;
    private Uri recordingUri;
    private ParcelFileDescriptor recordingFile;
    private String recordingName;
    private long recordingStartMs;
    private int iso = -1;
    private double exposureMs = -1;

    // Per-recording metrics for the technical report.
    private final JSONArray sessions = new JSONArray();
    private final JSONArray events = new JSONArray();
    private double sumFps, sumProcess, sumGain;
    private int statCount, noLightCount, lowLightCount;
    private int startThermal;
    private long slowSinceMs = 0;
    private String pendingExport;
    private SensorManager sensors;
    private Sensor rotationSensor;
    private float[] prevRotation;
    private long prevRotationNs;
    private volatile float sensorMotionPx = 0f;
    private float pixelsPerDegree = 19f;
    private double sumExposureMs, sumIso, sumMotion;
    private int infoCount, slowSeconds;
    private boolean liteDuringRecording;
    private final PowerManager.OnThermalStatusChangedListener thermalListener = this::onThermal;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("vision", MODE_PRIVATE);
        level = prefs.getInt("level", NightRenderer.LEVEL_NORMAL);
        fps = prefs.getInt("fps", 24);
        power = (PowerManager) getSystemService(POWER_SERVICE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildInterface();

        cameraThread = new HandlerThread("vision-camera");
        cameraThread.start();
        camera = new NightCamera(this, new Handler(cameraThread.getLooper()), this, this);
        sensors = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensors != null) rotationSensor = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        renderer = new NightRenderer(this, NightCamera.BUFFER.getWidth(), NightCamera.BUFFER.getHeight());
        renderer.setLevel(level);
        renderer.start();
        if (power != null) power.addThermalStatusListener(getMainExecutor(), thermalListener);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
    }

    // ---------------------------------------------------------------- interface

    private int dp(float v) { return (int) (getResources().getDisplayMetrics().density * v + 0.5f); }

    private GradientDrawable pill(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(22));
        d.setColor(fill);
        if (stroke != 0) d.setStroke(dp(1.5f), stroke);
        return d;
    }

    private TextView label(float size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setShadowLayer(4, 0, 1, 0xcc000000);
        return t;
    }

    private Button chip(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(TEXT);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setStateListAnimator(null);
        b.setPadding(dp(14), 0, dp(14), 0);
        return b;
    }

    private void buildInterface() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xff000000);

        preview = new SurfaceView(this);
        preview.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder h) { }
            @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
                // Draw the preview at video resolution; the display hardware scales it for free.
                if (w > 760) { h.setFixedSize(720, Math.round(720f * hh / w)); return; }
                renderer.setDisplay(h.getSurface(), w, hh);
            }
            @Override public void surfaceDestroyed(SurfaceHolder h) { renderer.clearDisplay(); }
        });
        preview.setContentDescription("Prévia da câmera. Segure para ver a imagem original sem filtro.");
        preview.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) setCompare(true);
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { setCompare(false); v.performClick(); }
            return true;
        });
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));

        compareLabel = label(15, 0xffffffff);
        compareLabel.setText("ORIGINAL · sem filtro");
        compareLabel.setBackground(pill(0xaa000000, 0));
        compareLabel.setPadding(dp(14), dp(6), dp(14), dp(6));
        compareLabel.setVisibility(View.GONE);
        root.addView(compareLabel, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        // Top bar
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(16), dp(8), dp(12), dp(8));
        top.setBackgroundColor(0x66000000);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(20, TEXT);
        title.setText("Vision");
        title.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(title);
        timer = label(17, RED);
        timer.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        timer.setPadding(dp(16), 0, 0, 0);
        row.addView(timer, new LinearLayout.LayoutParams(0, -2, 1f));
        Button menu = chip("⋮");
        menu.setTextSize(22);
        menu.setBackground(null);
        menu.setContentDescription("Mais opções");
        menu.setOnClickListener(this::showMenu);
        row.addView(menu);
        top.addView(row);
        lightChip = label(14, TEXT);
        lightChip.setPadding(0, dp(2), 0, dp(2));
        lightChip.setText("Abrindo a câmera…");
        top.addView(lightChip);
        hud = label(11, 0xaaffffff);
        hud.setTypeface(Typeface.MONOSPACE);
        top.addView(hud);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // Bottom controls
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        bottom.setPadding(dp(12), dp(10), dp(12), dp(12));
        bottom.setBackgroundColor(0x88000000);

        TextView levelTitle = label(13, 0xccffffff);
        levelTitle.setText("Filtro noturno");
        bottom.addView(levelTitle);
        LinearLayout levels = new LinearLayout(this);
        levels.setGravity(Gravity.CENTER);
        String[] names = {"Desligado", "Normal", "Forte"};
        levelButtons = new Button[3];
        for (int i = 0; i < 3; i++) {
            final int value = i;
            Button b = chip(names[i]);
            b.setOnClickListener(v -> selectLevel(value, true));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
            lp.setMargins(dp(4), dp(6), dp(4), dp(6));
            levels.addView(b, lp);
            levelButtons[i] = b;
        }
        bottom.addView(levels, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(8), 0, dp(4));
        torchButton = chip("Lanterna");
        torchButton.setOnClickListener(v -> toggleTorch());
        actions.addView(torchButton, new LinearLayout.LayoutParams(0, dp(48), 1f));

        recordButton = new FrameLayout(this);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(4), 0xffffffff);
        ring.setColor(0x00000000);
        recordButton.setBackground(ring);
        recordInner = new View(this);
        recordButton.addView(recordInner, new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER));
        recordButton.setContentDescription("Gravar vídeo");
        recordButton.setOnClickListener(v -> { if (recording) stopRecording(); else startRecording(); });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(dp(78), dp(78));
        rp.setMargins(dp(18), 0, dp(18), 0);
        actions.addView(recordButton, rp);

        fpsButton = chip("");
        fpsButton.setOnClickListener(v -> toggleFps());
        actions.addView(fpsButton, new LinearLayout.LayoutParams(0, dp(48), 1f));
        bottom.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        hint = label(12, 0x99ffffff);
        hint.setGravity(Gravity.CENTER);
        hint.setText("Segure a tela para comparar com o original");
        bottom.addView(hint);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top.setPadding(dp(16), dp(8) + bars.top, dp(12), dp(8));
            bottom.setPadding(dp(12), dp(10), dp(12), dp(12) + bars.bottom);
            return insets;
        });
        setContentView(root);
        refreshControls();
    }

    private void refreshControls() {
        for (int i = 0; i < levelButtons.length; i++)
            levelButtons[i].setBackground(i == level ? pill(0xff2f6df6, 0) : pill(0x33ffffff, 0x55ffffff));
        torchButton.setText(torch ? "Lanterna ✓" : "Lanterna");
        torchButton.setBackground(torch ? pill(0xffd9a400, 0) : pill(0x33ffffff, 0x55ffffff));
        fpsButton.setText(fps == 30 ? "Movimento rápido ✓" : "Movimento rápido");
        fpsButton.setBackground(fps == 30 ? pill(0xff2f6df6, 0) : pill(0x33ffffff, 0x55ffffff));
        fpsButton.setEnabled(!recording);
        fpsButton.setAlpha(recording ? 0.5f : 1f);
        GradientDrawable inner = new GradientDrawable();
        inner.setColor(RED);
        if (recording) inner.setCornerRadius(dp(8)); else inner.setShape(GradientDrawable.OVAL);
        recordInner.setBackground(inner);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) recordInner.getLayoutParams();
        lp.width = lp.height = dp(recording ? 30 : 58);
        recordInner.setLayoutParams(lp);
        recordButton.setContentDescription(recording ? "Parar gravação" : "Gravar vídeo");
        recordButton.setAlpha(stopping ? 0.4f : 1f);
        hint.setText(level == NightRenderer.LEVEL_OFF ? "Filtro desligado: grava a imagem da câmera como ela vem"
                : "Segure a tela para comparar com o original");
    }

    private void selectLevel(int value, boolean byUser) {
        level = value;
        prefs.edit().putInt("level", value).apply();
        renderer.setLevel(value);
        refreshControls();
        if (byUser) { renderer.setLite(false); log("level", String.valueOf(value)); }
    }

    private void toggleTorch() {
        if (!cameraOpen) return;
        if (!camera.hasFlash()) { toast("Este celular não informou lanterna para a câmera traseira."); return; }
        torch = !torch;
        camera.setTorch(torch);
        log("torch", String.valueOf(torch));
        refreshControls();
    }

    private void toggleFps() {
        if (recording) return;
        fps = fps == 30 ? 24 : 30;
        prefs.edit().putInt("fps", fps).apply();
        if (cameraOpen) camera.setFps(fps);
        toast(fps == 30 ? "30 FPS: movimento mais nítido, imagem um pouco mais escura."
                : "24 FPS: mais luz por quadro (recomendado no escuro).");
        refreshControls();
    }

    private void setCompare(boolean on) {
        boolean show = on && level != NightRenderer.LEVEL_OFF;
        renderer.setCompare(show);
        compareLabel.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void showMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "Como usar");
        m.getMenu().add(0, 2, 1, "Exportar relatório técnico (JSON)");
        m.getMenu().add(0, 3, 2, "Modo laboratório (diagnóstico)");
        m.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) showHelp();
            else if (item.getItemId() == 2) exportReport();
            else if (item.getItemId() == 3) {
                if (recording) toast("Pare a gravação primeiro.");
                else startActivity(new Intent(this, LabActivity.class));
            }
            return true;
        });
        m.show();
    }

    private void showHelp() {
        new AlertDialog.Builder(this)
                .setTitle("Como usar o Vision")
                .setMessage("• Toque no botão vermelho para gravar e toque de novo para parar. O vídeo vai para a Galeria, pasta Movies/Vision.\n\n"
                        + "• Filtro noturno:\n   Normal: clareia e limpa o chuvisco sem borrar o movimento.\n   Forte: limpa mais, para lugares bem escuros. Pode deixar um leve rastro em movimentos muito rápidos.\n   Desligado: grava sem processamento.\n\n"
                        + "• Segure o dedo na imagem para ver como ela seria sem o filtro.\n\n"
                        + "• Movimento rápido: grava a 30 quadros por segundo. Fica mais nítido ao correr ou virar rápido, mas entra menos luz. No escuro, deixe desligado (24 quadros).\n\n"
                        + "• Lanterna: no escuro total nenhum filtro consegue criar imagem, porque a câmera não recebe luz. A lanterna resolve.\n\n"
                        + "• O app não usa internet, microfone nem localização.")
                .setPositiveButton("Entendi", null)
                .show();
    }

    // ---------------------------------------------------------------- exposure loop inputs

    @Override public float meanGamma() { return renderer.rawMeanGamma(); }

    @Override public float motionPxPerSecond() {
        return Math.max(renderer.imageMotionPxPerSecond(), sensorMotionPx);
    }

    /** Fast movement mode accepts half the blur of the normal mode. */
    @Override public float blurBudgetPx() { return fps == 30 ? 1.5f : 3f; }

    @Override public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() != Sensor.TYPE_ROTATION_VECTOR) return;
        float[] r = new float[9];
        SensorManager.getRotationMatrixFromVector(r, e.values);
        if (prevRotation != null && e.timestamp > prevRotationNs) {
            double trace = 0;
            for (int i = 0; i < 9; i++) trace += prevRotation[i] * r[i];
            double deg = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (trace - 1) / 2))));
            float px = (float) (deg / ((e.timestamp - prevRotationNs) / 1e9) * pixelsPerDegree);
            // Fast attack, slow release: shorten exposure as soon as the phone starts moving.
            sensorMotionPx = px > sensorMotionPx ? px : sensorMotionPx * 0.9f + px * 0.1f;
        }
        prevRotation = r;
        prevRotationNs = e.timestamp;
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    // ---------------------------------------------------------------- camera / renderer callbacks

    @Override public void onInputReady(SurfaceTexture texture) {
        ui.post(() -> { inputTexture = texture; openCameraIfPossible(); });
    }

    private void openCameraIfPossible() {
        if (!resumed || cameraOpen || inputTexture == null
                || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        cameraOpen = true;
        camera.open(inputTexture, fps, torch);
    }

    @Override public void onCameraReady() {
        pixelsPerDegree = camera.pixelsPerDegree();
        ui.post(() -> { log("camera_ready", "id=" + camera.cameraId() + " fps=" + fps + " pxPerDeg=" + pixelsPerDegree);
            if (!camera.hasFlash()) torchButton.setAlpha(0.5f); });
    }

    @Override public void onCameraError(String message) {
        ui.post(() -> {
            log("camera_error", message);
            lightChip.setTextColor(RED);
            lightChip.setText(message);
            if (recording) stopRecording();
        });
    }

    @Override public void onCaptureInfo(int iso, double exposureMs, int afState) {
        this.iso = iso;
        this.exposureMs = exposureMs;
        if (recording && iso > 0 && exposureMs > 0) ui.post(() -> {
            sumIso += iso; sumExposureMs += exposureMs; sumMotion += motionPxPerSecond(); infoCount++;
        });
    }

    @Override public void onFailure(String message) {
        ui.post(() -> {
            log("pipeline_error", message);
            lightChip.setTextColor(RED);
            lightChip.setText(message + " · use o Modo laboratório no menu ⋮");
            if (recording) stopRecording();
        });
    }

    @Override public void onStats(NightRenderer.Stats s) {
        ui.post(() -> showStats(s));
    }

    private void showStats(NightRenderer.Stats s) {
        if (s.light == FrameAnalyzer.LIGHT_NONE) {
            lightChip.setTextColor(RED);
            lightChip.setText(torch ? "Luz insuficiente mesmo com lanterna: aproxime-se do que quer filmar"
                    : "Luz insuficiente: a câmera quase não recebe imagem. Ligue a lanterna.");
        } else if (s.light == FrameAnalyzer.LIGHT_LOW) {
            lightChip.setTextColor(AMBER);
            lightChip.setText(s.level == NightRenderer.LEVEL_OFF ? "Pouca luz · ligue o filtro noturno" : "Pouca luz · filtro noturno ativo");
        } else {
            lightChip.setTextColor(GREEN);
            lightChip.setText(s.level == NightRenderer.LEVEL_OFF ? "Luz suficiente" : "Luz suficiente · filtro ativo");
        }
        hud.setText(String.format(Locale.US, "%.0f fps · ISO %s · %s ms%s · ganho %.1fx · %.0f ms/quadro%s",
                s.fps, iso < 0 ? "?" : String.valueOf(iso), exposureMs < 0 ? "?" : String.format(Locale.US, "%.1f", exposureMs),
                camera.manualExposure() ? "" : " (auto)", s.gain, s.processMs, s.lite ? " · leve" : ""));

        if (recording) {
            sumFps += s.fps; sumProcess += s.processMs; sumGain += s.gain; statCount++;
            if (s.fps < fps * 0.8f) slowSeconds++;
            if (s.lite) liteDuringRecording = true;
            if (s.light == FrameAnalyzer.LIGHT_NONE) noLightCount++;
            else if (s.light == FrameAnalyzer.LIGHT_LOW) lowLightCount++;
        }
        // If the phone cannot keep up, step down instead of dropping frames:
        // Forte -> Normal -> Normal leve (no spatial pass).
        long now = SystemClock.elapsedRealtime();
        boolean canStepDown = s.level == NightRenderer.LEVEL_STRONG || (s.level == NightRenderer.LEVEL_NORMAL && !s.lite);
        if (canStepDown && s.fps < fps * 0.85f) {
            if (slowSinceMs == 0) slowSinceMs = now;
            else if (now - slowSinceMs > 2500) {
                slowSinceMs = 0;
                if (s.level == NightRenderer.LEVEL_STRONG) {
                    selectLevel(NightRenderer.LEVEL_NORMAL, false);
                    log("auto_level", "strong->normal fps=" + s.fps);
                    toast("O celular não acompanhou o filtro Forte; mudei para Normal.");
                } else {
                    renderer.setLite(true);
                    log("auto_lite", "fps=" + s.fps + " ms=" + s.processMs);
                }
            }
        } else slowSinceMs = 0;
    }

    private void onThermal(int status) {
        log("thermal", String.valueOf(status));
        if (status >= PowerManager.THERMAL_STATUS_SEVERE && level == NightRenderer.LEVEL_STRONG) {
            selectLevel(NightRenderer.LEVEL_NORMAL, false);
            toast("Celular quente: filtro mudou para Normal.");
        }
        if (status >= PowerManager.THERMAL_STATUS_CRITICAL && recording) {
            stopRecording();
            toast("Celular muito quente: gravação encerrada para proteger o aparelho.");
        }
    }

    // ---------------------------------------------------------------- recording

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!recording) { timer.setText(""); return; }
            long s = (SystemClock.elapsedRealtime() - recordingStartMs) / 1000;
            timer.setText(String.format(Locale.US, "● %02d:%02d", s / 60, s % 60));
            ui.postDelayed(this, 500);
        }
    };

    private void startRecording() {
        if (recording || stopping) return;
        if (!cameraOpen) { toast("A câmera ainda não está pronta."); return; }
        try {
            recordingName = "Vision_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".mp4";
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Video.Media.DISPLAY_NAME, recordingName);
            cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Vision");
            cv.put(MediaStore.Video.Media.IS_PENDING, 1);
            recordingUri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
            if (recordingUri == null) throw new IllegalStateException("a Galeria não criou o arquivo");
            recordingFile = getContentResolver().openFileDescriptor(recordingUri, "rw");
            if (recordingFile == null) throw new IllegalStateException("arquivo indisponível");
            if (!renderer.startRecording(recordingFile.getFileDescriptor(), fps))
                throw new IllegalStateException("o processamento de vídeo não está pronto");
        } catch (Exception e) {
            discardRecordingFile();
            log("record_start_error", e.getMessage());
            toast("Não foi possível gravar: " + e.getMessage());
            return;
        }
        recording = true;
        recordingStartMs = SystemClock.elapsedRealtime();
        sumFps = sumProcess = sumGain = 0; statCount = noLightCount = lowLightCount = 0;
        sumExposureMs = sumIso = sumMotion = 0; infoCount = slowSeconds = 0; liteDuringRecording = false;
        startThermal = power == null ? -1 : power.getCurrentThermalStatus();
        log("record_start", "fps=" + fps + " level=" + level + " torch=" + torch);
        refreshControls();
        ui.post(tick);
    }

    private void stopRecording() {
        if (!recording || stopping) return;
        stopping = true;
        refreshControls();
        renderer.stopRecording((ok, frames) -> ui.post(() -> onRecordingFinished(ok, frames)));
    }

    private void onRecordingFinished(boolean ok, long frames) {
        if (!recording) return;
        long durationMs = SystemClock.elapsedRealtime() - recordingStartMs;
        try { if (recordingFile != null) recordingFile.close(); } catch (Exception ignored) { }
        recordingFile = null;
        if (recordingUri != null) {
            if (ok) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Video.Media.IS_PENDING, 0);
                getContentResolver().update(recordingUri, cv, null, null);
                toast("Vídeo salvo na Galeria (Movies/Vision).");
            } else {
                getContentResolver().delete(recordingUri, null, null);
                toast("A gravação falhou e foi descartada.");
            }
        }
        recordingUri = null;
        try {
            JSONObject s = new JSONObject();
            s.put("file", recordingName);
            s.put("ok", ok);
            s.put("durationMs", durationMs);
            s.put("framesWritten", frames);
            s.put("averageFps", durationMs > 0 ? frames * 1000.0 / durationMs : 0);
            s.put("requestedFps", fps);
            s.put("filterLevel", level);
            s.put("torch", torch);
            s.put("meanPipelineFps", statCount == 0 ? 0 : sumFps / statCount);
            s.put("meanProcessMsPerFrame", statCount == 0 ? 0 : sumProcess / statCount);
            s.put("meanDigitalGain", statCount == 0 ? 0 : sumGain / statCount);
            s.put("fractionNoLight", statCount == 0 ? 0 : (double) noLightCount / statCount);
            s.put("fractionLowLight", statCount == 0 ? 0 : (double) lowLightCount / statCount);
            s.put("meanExposureMs", infoCount == 0 ? 0 : sumExposureMs / infoCount);
            s.put("meanIso", infoCount == 0 ? 0 : sumIso / infoCount);
            s.put("meanMotionPxPerSecond", infoCount == 0 ? 0 : sumMotion / infoCount);
            s.put("manualExposure", camera.manualExposure());
            s.put("liteProcessing", liteDuringRecording);
            s.put("fractionSlow", statCount == 0 ? 0 : (double) slowSeconds / statCount);
            s.put("thermalStart", startThermal);
            s.put("thermalEnd", power == null ? -1 : power.getCurrentThermalStatus());
            sessions.put(s);
        } catch (Exception ignored) { }
        recording = false;
        stopping = false;
        refreshControls();
    }

    /** Synchronous stop used when the app leaves the screen. */
    private void stopRecordingNow() {
        if (!recording) return;
        if (stopping) { renderer.waitIdle(); return; }
        stopping = true;
        final boolean[] result = {false};
        final long[] count = {0};
        renderer.stopRecordingBlocking((ok, frames) -> { result[0] = ok; count[0] = frames; });
        onRecordingFinished(result[0], count[0]);
    }

    private void discardRecordingFile() {
        try { if (recordingFile != null) recordingFile.close(); } catch (Exception ignored) { }
        recordingFile = null;
        if (recordingUri != null) {
            try { getContentResolver().delete(recordingUri, null, null); } catch (Exception ignored) { }
        }
        recordingUri = null;
    }

    // ---------------------------------------------------------------- report

    private void exportReport() {
        if (recording) { toast("Pare a gravação antes de exportar."); return; }
        try {
            JSONObject data = Diagnostic.inventory(this);
            data.put("appMode", "night_recorder");
            data.put("selectedCameraId", camera.cameraId());
            data.put("nightSessions", new JSONArray(sessions.toString()));
            data.put("events", new JSONArray(events.toString()));
            data.put("note", "Medições do processamento noturno. Não contém imagens.");
            pendingExport = data.toString(2);
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE, "Vision_relatorio_" + System.currentTimeMillis() + ".json");
            startActivityForResult(i, REQ_EXPORT);
        } catch (Exception e) {
            toast("Não foi possível exportar: " + e.getMessage());
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent intent) {
        super.onActivityResult(request, result, intent);
        if (request != REQ_EXPORT || result != RESULT_OK || intent == null || intent.getData() == null) return;
        try (OutputStream out = getContentResolver().openOutputStream(intent.getData())) {
            if (out == null) throw new IllegalStateException("arquivo indisponível");
            out.write(pendingExport.getBytes(StandardCharsets.UTF_8));
            toast("Relatório exportado.");
        } catch (Exception e) {
            toast("Falha ao salvar relatório: " + e.getMessage());
        }
    }

    private void log(String type, String detail) {
        try {
            JSONObject e = new JSONObject();
            e.put("ms", System.currentTimeMillis());
            e.put("type", type);
            e.put("detail", detail);
            if (events.length() < 2000) events.put(e);
        } catch (Exception ignored) { }
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    // ---------------------------------------------------------------- lifecycle

    @Override public void onRequestPermissionsResult(int request, String[] names, int[] grants) {
        super.onRequestPermissionsResult(request, names, grants);
        if (request != REQ_CAMERA) return;
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) openCameraIfPossible();
        else {
            lightChip.setTextColor(RED);
            lightChip.setText("Sem permissão da câmera. Libere em Configurações > Apps > Vision.");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        prevRotation = null;
        if (sensors != null && rotationSensor != null)
            sensors.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME);
        openCameraIfPossible();
    }

    @Override protected void onPause() {
        resumed = false;
        if (sensors != null) sensors.unregisterListener(this);
        stopRecordingNow();
        if (cameraOpen) { camera.close(); cameraOpen = false; }
        if (torch) { torch = false; refreshControls(); }
        setCompare(false);
        super.onPause();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (power != null) power.removeThermalStatusListener(thermalListener);
        renderer.release();
        if (cameraThread != null) cameraThread.quitSafely();
        super.onDestroy();
    }
}
