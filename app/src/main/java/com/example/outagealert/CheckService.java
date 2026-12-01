package com.example.outagealert;

import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Date;

/** Loads the page in a hidden WebView, searches the tables and reports the result. */
public class CheckService extends Service {
    private static final int ATTEMPTS = 3;
    private static final long TIMEOUT_MS = 90_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView web;
    private PowerManager.WakeLock lock;
    private String script;
    private int attempt;
    private int discom;
    private long started;
    private boolean running;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        android.app.Notification n = Notifier.builder(this, "progress", NotificationManager.IMPORTANCE_LOW)
                .setContentTitle("Checking outage list...").build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(999, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(999, n);
        }
        if (running) return START_NOT_STICKY;
        running = true;
        lock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "outagealert:check");
        lock.acquire(10 * 60_000L);
        try (InputStream in = getAssets().open("extract.js")) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int read; (read = in.read(buf)) > 0; ) bytes.write(buf, 0, read);
            script = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            attempt = 0;
            discom = Prefs.discom(this);
            load();
        } catch (IOException | RuntimeException e) {
            fail(e.getMessage());
        }
        return START_NOT_STICKY;
    }

    private void load() {
        attempt++;
        destroyWeb();
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setBlockNetworkImage(true);
        web.setWebViewClient(new WebViewClient());
        started = System.currentTimeMillis();
        web.loadUrl(Prefs.url(discom)); /**web.loadUrl(URL);*/
        handler.postDelayed(this::poll, 3000);
    }

    private void poll() {
        final WebView current = web;
        if (current == null) return;
        String call = script.trim() + "(" + JSONObject.quote(Prefs.keyword(this)) + ")";
        current.evaluateJavascript(call, value -> {
            if (current != web) return;
            try {
                JSONObject result = new JSONObject(value);
                if (result.getBoolean("ready")) { report(result); return; }
            } catch (JSONException ignored) {
                // Page not ready yet.
            }
        });
        handler.postDelayed(() -> {
            if (current != web) return;
            if (System.currentTimeMillis() - started < TIMEOUT_MS) { poll(); return; }
            destroyWeb();
            if (attempt < ATTEMPTS) handler.postDelayed(this::load, 60_000);
            else fail("The page did not load. Check your internet or open the website.");
        }, 3000);
    }

    private void report(JSONObject r) throws JSONException {
        destroyWeb();
        String keyword = Prefs.keyword(this);
        String updated = r.getString("updated");
        if (r.getInt("tables") == 0) {
            fail("Page loaded but no table was found (site may have changed or has no data). Last updated: " + updated);
            return;
        }
        JSONArray m = r.getJSONArray("matches");
        getSystemService(NotificationManager.class).cancelAll();
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < m.length(); i++) {
            JSONObject row = m.getJSONObject(i);
            all.append(row.getString("title")).append('\n').append(row.getString("text")).append("\n\n");
            if (i < 10) Notifier.show(this, 100 + i, row.getString("title"), row.getString("text"));
        }
        String summary = Prefs.NAMES[discom] + ": " + m.length() + " match(es) for \"" + keyword + "\" in " + r.getInt("rows")
                + " rows. Site updated: " + updated;
        // A short summary is always sent, so silence never means "it did not run".
        Notifier.show(this, 1, m.length() == 0 ? "No match today" : "Keyword found", summary);
        finish(summary + "\n\n" + all);
    }

    private void fail(String why) {
        Notifier.show(this, 1, "Outage check FAILED", why);
        finish(Prefs.NAMES[discom] + " check failed: " + why);
    }

    private void finish(String result) {
        String when = DateFormat.getDateTimeInstance().format(new Date());
        Prefs.get(this).edit().putString("result", "Checked " + when + "\n" + result).apply();
        stopSelf();
    }

    private void destroyWeb() {
        if (web != null) { web.destroy(); web = null; }
    }

    @Override public void onTimeout(int startId, int fgsType) { stopSelf(); }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        destroyWeb();
        running = false;
        if (lock != null && lock.isHeld()) lock.release();
        super.onDestroy();
    }
}
