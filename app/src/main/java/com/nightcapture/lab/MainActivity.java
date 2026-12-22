package com.nightcapture.lab;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Vision 0.8: simple recorder. The video goes straight from the camera to the
 * hardware encoder (RecorderService / CaptureEngine); this screen only shows a
 * preview and the controls. Volume-down starts and stops a recording, "Tela
 * preta" hides everything while recording, "Pronto" keeps it ready after
 * leaving the app.
 */
public final class MainActivity extends Activity implements RecorderService.Ui {
    private static final int REQ_PERMISSIONS = 301, REQ_EXPORT = 302;
    private static final int RED = 0xffff5b5b, TEXT = 0xffe9eef4, BLUE = 0xff2f6df6, AMBER = 0xffd9a400;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private RecorderService service;
    private boolean started = false;

    private SurfaceView preview;
    private TextView status, hud, timer;
    private Button brightButton, torchButton, readyButton, blackButton;
    private View recordInner;
    private FrameLayout recordButton, blackScreen;
    private boolean black = false;
    private String pendingExport;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((RecorderService.LocalBinder) binder).service();
            service.attach(MainActivity.this);
            if (started) service.setVisible(true);
            if (preview.getHolder().getSurface().isValid()) {
                android.graphics.Rect r = preview.getHolder().getSurfaceFrame();
                service.setPreviewWindow(preview.getHolder().getSurface(), r.width(), r.height());
            }
            service.setPreviewDrawing(!black);
            refresh();
        }
        @Override public void onServiceDisconnected(ComponentName name) { service = null; }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("vision", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildInterface();
        List<String> missing = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS})
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), REQ_PERMISSIONS);
        bindService(new Intent(this, RecorderService.class), connection, BIND_AUTO_CREATE);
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
        b.setTextSize(14);
        b.setTextColor(TEXT);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setStateListAnimator(null);
        b.setPadding(dp(10), 0, dp(10), 0);
        return b;
    }

    private void buildInterface() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xff000000);

        preview = new SurfaceView(this);
        preview.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder h) { }
            @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
                if (w > 760) { h.setFixedSize(720, Math.round(720f * hh / w)); return; }
                if (service != null) service.setPreviewWindow(h.getSurface(), w, hh);
            }
            @Override public void surfaceDestroyed(SurfaceHolder h) { if (service != null) service.clearPreviewWindow(); }
        });
        preview.setContentDescription("Prévia da câmera");
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));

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
        status = label(14, TEXT);
        status.setText("Abrindo a câmera…");
        top.addView(status);
        hud = label(11, 0xaaffffff);
        hud.setTypeface(Typeface.MONOSPACE);
        top.addView(hud);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        bottom.setBackgroundColor(0x88000000);

        LinearLayout chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER);
        brightButton = chip("");
        brightButton.setOnClickListener(v -> cycleBright());
        readyButton = chip("");
        readyButton.setOnClickListener(v -> toggleReady());
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        cp.setMargins(dp(4), dp(4), dp(4), dp(4));
        chips.addView(brightButton, cp);
        chips.addView(readyButton, new LinearLayout.LayoutParams(cp));
        bottom.addView(chips, new LinearLayout.LayoutParams(-1, -2));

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
        recordButton.setBackground(ring);
        recordInner = new View(this);
        recordButton.addView(recordInner, new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER));
        recordButton.setOnClickListener(v -> { if (service != null) service.toggleRecording("botao"); });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(dp(78), dp(78));
        rp.setMargins(dp(18), 0, dp(18), 0);
        actions.addView(recordButton, rp);
        blackButton = chip("Tela preta");
        blackButton.setOnClickListener(v -> setBlack(true));
        actions.addView(blackButton, new LinearLayout.LayoutParams(0, dp(48), 1f));
        bottom.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        TextView hint = label(12, 0x99ffffff);
        hint.setGravity(Gravity.CENTER);
        hint.setText("Volume para baixo também grava e para");
        bottom.addView(hint);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        // Discreet mode: everything black, minimum brightness. Double tap or Back to leave.
        blackScreen = new FrameLayout(this);
        blackScreen.setBackgroundColor(0xff000000);
        blackScreen.setVisibility(View.GONE);
        TextView blackHint = label(12, 0x33ffffff);
        blackHint.setText("toque 2× para voltar");
        blackScreen.addView(blackHint, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) { setBlack(false); return true; }
            @Override public boolean onDown(MotionEvent e) { return true; }
        });
        blackScreen.setOnTouchListener((v, e) -> { detector.onTouchEvent(e); if (e.getAction() == MotionEvent.ACTION_UP) v.performClick(); return true; });
        root.addView(blackScreen, new FrameLayout.LayoutParams(-1, -1));

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top.setPadding(dp(16), dp(8) + bars.top, dp(12), dp(8));
            bottom.setPadding(dp(12), dp(10), dp(12), dp(12) + bars.bottom);
            return insets;
        });
        setContentView(root);
        refresh();
    }

    private void refresh() {
        boolean rec = service != null && service.isRecording();
        boolean armed = service != null && service.isArmed();
        int bright = prefs.getInt("brighten", 1);
        brightButton.setText(bright == 0 ? "Clarear: não" : bright == 1 ? "Clarear: leve" : "Clarear: forte");
        brightButton.setBackground(bright > 0 ? pill(BLUE, 0) : pill(0x33ffffff, 0x55ffffff));
        readyButton.setText(armed ? "Pronto: ligado" : "Pronto: desligado");
        readyButton.setBackground(armed ? pill(0xff2e9e5b, 0) : pill(0x33ffffff, 0x55ffffff));
        boolean torch = prefs.getBoolean("torchOn", false);
        torchButton.setText(torch ? "Lanterna ✓" : "Lanterna");
        torchButton.setBackground(torch ? pill(AMBER, 0) : pill(0x33ffffff, 0x55ffffff));
        blackButton.setBackground(pill(0x33ffffff, 0x55ffffff));
        GradientDrawable inner = new GradientDrawable();
        inner.setColor(RED);
        if (rec) inner.setCornerRadius(dp(8)); else inner.setShape(GradientDrawable.OVAL);
        recordInner.setBackground(inner);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) recordInner.getLayoutParams();
        lp.width = lp.height = dp(rec ? 30 : 58);
        recordInner.setLayoutParams(lp);
        recordButton.setContentDescription(rec ? "Parar gravação" : "Gravar vídeo");
        String fmt = (prefs.getBoolean("fullHd", true) ? "1080p" : "720p") + " · " + prefs.getInt("fps", 24) + " fps"
                + (prefs.getBoolean("audio", true) ? " · som" : " · sem som");
        if (service == null || !service.isCameraOpen()) status.setText("Abrindo a câmera…");
        else if (rec) status.setText("● Gravando · pode apagar a tela · " + fmt);
        else status.setText((armed ? "Pronto (funciona fora do app) · " : "Pronto para gravar · ") + fmt);
        ui.removeCallbacks(tick);
        if (rec) ui.post(tick); else timer.setText("");
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (service == null || !service.isRecording()) { timer.setText(""); return; }
            long s = (SystemClock.elapsedRealtime() - service.recordStartMs()) / 1000;
            timer.setText(String.format(Locale.US, "● %02d:%02d", s / 60, s % 60));
            ui.postDelayed(this, 500);
        }
    };

    private void cycleBright() {
        int b = (prefs.getInt("brighten", 1) + 1) % 3;
        prefs.edit().putInt("brighten", b).apply();
        if (service != null) service.reloadSettings();
        refresh();
    }

    private void toggleTorch() {
        if (service == null) return;
        if (!service.hasFlash()) { toast("Lanterna indisponível."); return; }
        service.setTorch(!prefs.getBoolean("torchOn", false));
        refresh();
    }

    private void toggleReady() {
        if (service == null) return;
        boolean next = !service.isArmed();
        service.setArmed(next);
        if (next) toast("Pronto: pode sair do app ou apagar a tela. Volume para baixo grava. Para desligar, use a notificação.");
        refresh();
    }

    private void setBlack(boolean on) {
        black = on;
        blackScreen.setVisibility(on ? View.VISIBLE : View.GONE);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = on ? 0.0f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            if (on) {
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                c.hide(WindowInsets.Type.systemBars());
            } else c.show(WindowInsets.Type.systemBars());
        }
        if (service != null) service.setPreviewDrawing(!on);
    }

    // ---------------------------------------------------------------- keys

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN && prefs.getBoolean("volumeKey", true) && service != null) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                ReportStore.get(this).event("volume_key_app", black ? "tela_preta" : "tela_normal");
                service.toggleRecording(black ? "volume_tela_preta" : "volume_app");
            }
            return true;
        }
        if (black && e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) setBlack(false);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------------------------------------------------------------- menu

    private void showMenu(View anchor) {
        boolean rec = service != null && service.isRecording();
        PopupMenu m = new PopupMenu(this, anchor);
        Menu menu = m.getMenu();
        menu.add(0, 1, 0, "Como usar");
        menu.add(0, 2, 0, "Qualidade: " + (prefs.getBoolean("fullHd", true) ? "1080p" : "720p")).setEnabled(!rec);
        menu.add(0, 3, 0, "Quadros: " + prefs.getInt("fps", 24) + " por segundo").setEnabled(!rec);
        menu.add(0, 4, 0, "Som: " + (prefs.getBoolean("audio", true) ? "ligado" : "desligado")).setEnabled(!rec);
        menu.add(0, 5, 0, "Botão de volume: " + (prefs.getBoolean("volumeKey", true) ? "ligado" : "desligado"));
        menu.add(0, 6, 0, "Vibrar ao gravar/parar: " + (prefs.getBoolean("vibrate", true) ? "sim" : "não"));
        menu.add(0, 7, 0, "Nitidez em movimento: " + (prefs.getBoolean("motionSharp", true) ? "ligada" : "desligada"));
        int nr = prefs.getInt("noise", 1);
        menu.add(0, 8, 0, "Limpeza do chip: " + (nr == 0 ? "padrão" : nr == 1 ? "alta" : "alta + 3DNR (teste)"));
        menu.add(0, 9, 0, "Exportar relatório (" + ReportStore.get(this).sessionCount() + " gravações)");
        menu.add(0, 10, 0, "Limpar relatório");
        menu.add(0, 11, 0, "Preparar o celular Xiaomi");
        menu.add(0, 12, 0, "Filtro ao vivo (antigo, experimental)").setEnabled(!rec && (service == null || !service.isArmed()));
        menu.add(0, 13, 0, "Modo laboratório").setEnabled(!rec && (service == null || !service.isArmed()));
        m.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: showHelp(); break;
                case 2: flip("fullHd", true); break;
                case 3: prefs.edit().putInt("fps", prefs.getInt("fps", 24) == 24 ? 30 : 24).apply(); settingsChanged(); break;
                case 4: flip("audio", true); break;
                case 5: flip("volumeKey", true); break;
                case 6: flip("vibrate", true); break;
                case 7: flip("motionSharp", true); break;
                case 8: prefs.edit().putInt("noise", (nr + 1) % 3).apply(); settingsChanged(); break;
                case 9: exportReport(); break;
                case 10: confirmClear(); break;
                case 11: showXiaomiSetup(); break;
                case 12: startActivity(new Intent(this, LiveFilterActivity.class)); break;
                case 13: startActivity(new Intent(this, LabActivity.class)); break;
                default: return false;
            }
            return true;
        });
        m.show();
    }

    private void flip(String key, boolean def) {
        prefs.edit().putBoolean(key, !prefs.getBoolean(key, def)).apply();
        settingsChanged();
    }

    private void settingsChanged() {
        ReportStore.get(this).event("settings", prefs.getAll().toString());
        if (service != null) service.reloadSettings();
        refresh();
    }

    private void showHelp() {
        new AlertDialog.Builder(this)
                .setTitle("Como usar")
                .setMessage("• Botão vermelho ou VOLUME PARA BAIXO: começa e para a gravação.\n\n"
                        + "• Tela preta: deixa a tela toda escura enquanto grava. Toque 2× (ou Voltar) para sair.\n\n"
                        + "• Pronto: o Vision continua pronto depois que você sai do app ou apaga a tela. "
                        + "Aí o volume para baixo e a notificação gravam e param. O celular vibra 1× ao começar e 2× ao parar.\n\n"
                        + "• A gravação continua com a tela apagada ou com outro app aberto. Para parar: volume, notificação ou botão.\n\n"
                        + "• Clarear: deixa as sombras mais claras, feito pelo chip da câmera (não pesa).\n\n"
                        + "• Vídeos longos são salvos em partes de ~10 min (Movies/Vision).\n\n"
                        + "• O ponto verde do Android e a notificação aparecem sempre que a câmera está em uso.")
                .setPositiveButton("Entendi", null).show();
    }

    private void showXiaomiSetup() {
        new AlertDialog.Builder(this)
                .setTitle("Preparar o celular Xiaomi")
                .setMessage("Para o HyperOS não fechar o Vision durante a gravação:\n\n"
                        + "1. Bateria → Sem restrições.\n"
                        + "2. Início automático → ligado.\n"
                        + "3. Na tela de apps recentes, segure o Vision e toque no cadeado.\n\n"
                        + "Os botões abaixo abrem as telas certas (se o sistema permitir).")
                .setPositiveButton("Configurações do app", (d, w) -> startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
                .setNeutralButton("Início automático", (d, w) -> {
                    try {
                        startActivity(new Intent().setComponent(new ComponentName("com.miui.securitycenter",
                                "com.miui.permcenter.autostart.AutoStartManagementActivity")));
                    } catch (Exception e) { toast("Abra Segurança → Apps → Início automático."); }
                })
                .setNegativeButton("Fechar", null).show();
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setMessage("Apagar as medições guardadas? (Os vídeos não são apagados.)")
                .setPositiveButton("Apagar", (d, w) -> { ReportStore.get(this).clear(); toast("Relatório limpo."); })
                .setNegativeButton("Cancelar", null).show();
    }

    private void exportReport() {
        try {
            JSONObject data = Diagnostic.inventory(this);
            data.put("appMode", "hardware_recorder");
            data.put("currentSettings", new JSONObject(prefs.getAll()));
            data.put("recordings", ReportStore.get(this).sessions());
            data.put("events", ReportStore.get(this).events());
            data.put("note", "Medições das gravações desde a última limpeza. Não contém imagens.");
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

    // ---------------------------------------------------------------- service callbacks

    @Override public void onServiceState() { refresh(); }

    @Override public void onInfo(int iso, double exposureMs, boolean manual, float fps, int shake) {
        hud.setText(String.format(Locale.US, "%.1f fps · ISO %d · %.1f ms%s · movimento %s",
                fps, iso, exposureMs, manual ? " (curta)" : "", shake == 0 ? "parado" : shake == 1 ? "lento" : "rápido"));
    }

    @Override public void onMessage(String text) { toast(text); }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    // ---------------------------------------------------------------- lifecycle

    @Override public void onRequestPermissionsResult(int request, String[] names, int[] grants) {
        super.onRequestPermissionsResult(request, names, grants);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            status.setText("Sem permissão da câmera. Libere em Configurações > Apps > Vision.");
            return;
        }
        if (service != null && started) service.setVisible(true);
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        if (service != null && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
            service.setVisible(true);
        refresh();
    }

    @Override protected void onStop() {
        started = false;
        if (black) setBlack(false);
        if (service != null) service.setVisible(false);
        super.onStop();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (service != null) service.detach(this);
        unbindService(connection);
        super.onDestroy();
    }
}
