package com.nightcapture.lab;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Recording metrics and events kept in a private file, so the exported report
 * contains every recording since the last "Limpar relatório", even if the app
 * was closed in between. Never contains images.
 */
final class ReportStore {
    private static ReportStore instance;
    private final File file;
    private JSONArray sessions = new JSONArray(), events = new JSONArray();

    static synchronized ReportStore get(Context context) {
        if (instance == null) instance = new ReportStore(context.getApplicationContext());
        return instance;
    }

    private ReportStore(Context context) {
        file = new File(context.getFilesDir(), "vision_relatorio.json");
        try {
            if (file.exists()) {
                JSONObject o = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
                sessions = o.optJSONArray("sessions") != null ? o.getJSONArray("sessions") : new JSONArray();
                events = o.optJSONArray("events") != null ? o.getJSONArray("events") : new JSONArray();
            }
        } catch (Exception ignored) { }
    }

    synchronized void addSession(JSONObject s) { sessions.put(s); save(); }

    synchronized void event(String type, String detail) {
        try {
            JSONObject e = new JSONObject();
            e.put("ms", System.currentTimeMillis());
            e.put("type", type);
            e.put("detail", detail);
            if (events.length() >= 3000) events.remove(0);
            events.put(e);
            save();
        } catch (Exception ignored) { }
    }

    synchronized int sessionCount() { return sessions.length(); }

    synchronized JSONArray sessions() {
        try { return new JSONArray(sessions.toString()); } catch (Exception e) { return new JSONArray(); }
    }

    synchronized JSONArray events() {
        try { return new JSONArray(events.toString()); } catch (Exception e) { return new JSONArray(); }
    }

    synchronized void clear() { sessions = new JSONArray(); events = new JSONArray(); save(); }

    private void save() {
        try {
            JSONObject o = new JSONObject();
            o.put("sessions", sessions);
            o.put("events", events);
            File tmp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(o.toString().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!tmp.renameTo(file)) Files.copy(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ignored) { }
    }
}
