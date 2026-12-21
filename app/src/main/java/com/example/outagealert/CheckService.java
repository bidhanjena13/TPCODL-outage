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
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Loads the page in a hidden WebView, searches the planned outages and reports the result. */
public class CheckService extends Service {
    /** Quiet checks only refresh the area names and send no notification. */
    static final String QUIET = "quiet";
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
    private boolean quiet;
    private boolean again;
    private boolean againQuiet;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        android.app.Notification n = Notifier.builder(this, "progress", NotificationManager.IMPORTANCE_LOW)
                .setContentTitle("Checking outage list...").build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(999, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(999, n);
        }
        boolean wantQuiet = i != null && i.getBooleanExtra(QUIET, false);
        if (running) {
            // Run once more afterwards, as the website or request may have changed.
            againQuiet = wantQuiet && (!again || againQuiet);
            again = true;
            return START_NOT_STICKY;
        }
        running = true;
        quiet = wantQuiet;
        Prefs.get(this).edit().putBoolean("checking", true).apply();
        lock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "outagealert:check");
        lock.acquire(15 * 60_000L);
        try (InputStream in = getAssets().open("extract.js")) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int read; (read = in.read(buf)) > 0; ) bytes.write(buf, 0, read);
            script = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            begin();
        } catch (IOException | RuntimeException e) {
            fail(e.getMessage());
        }
        return START_NOT_STICKY;
    }

    private void begin() {
        attempt = 0;
        discom = Prefs.discom(this);
        load();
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
        web.loadUrl(Prefs.url(discom));
        handler.postDelayed(this::poll, 3000);
    }

    private void poll() {
        final WebView current = web;
        if (current == null) return;
        String call = script.trim() + "(" + new JSONArray(Prefs.areas(this, discom)) + ","
                + day(0) + "," + day(1) + "," + nowMinutes() + ")";
        current.evaluateJavascript(call, value -> {
            if (current != web) return;
            JSONObject result;
            try {
                result = new JSONObject(value);
                if (!result.getBoolean("ready")) return;
            } catch (JSONException notReady) {
                return;
            }
            try {
                report(result);
            } catch (JSONException e) {
                fail("Could not read the page result.");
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

    /** Date in India as yyyymmdd, offset by a number of days. */
    private static int day(int offset) {
        Calendar d = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"), Locale.US);
        d.add(Calendar.DAY_OF_YEAR, offset);
        return d.get(Calendar.YEAR) * 10000 + (d.get(Calendar.MONTH) + 1) * 100 + d.get(Calendar.DAY_OF_MONTH);
    }

    /** Minutes since midnight in India. */
    private static int nowMinutes() {
        Calendar d = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"), Locale.US);
        return d.get(Calendar.HOUR_OF_DAY) * 60 + d.get(Calendar.MINUTE);
    }

    private void report(JSONObject r) throws JSONException {
        destroyWeb();
        if (!r.getString("error").isEmpty()) { fail(r.getString("error")); return; }

        JSONArray names = r.getJSONArray("names");
        List<String> found = new ArrayList<>();
        for (int i = 0; i < names.length(); i++) found.add(names.getString(i));
        Prefs.setKnown(this, discom, Names.merge(Prefs.known(this, discom), found));

        JSONArray m = r.getJSONArray("matches");
        boolean noAreas = Prefs.areas(this, discom).isEmpty();
        String status = "Checked " + now() + "\nSite updated: " + r.getString("updated");
        String note = r.optString("note", "");
        if (!note.isEmpty()) status += "\n" + note;
        if (noAreas) status += "\nNo areas selected.";
        else if (m.length() == 0) status += "\nNo outage found for your areas.";
        save(status, m);

        if (!quiet) notifyResult(m, noAreas);
        finish();
    }

    private void notifyResult(JSONArray m, boolean noAreas) throws JSONException {
        String site = Prefs.NAMES[discom];
        if (noAreas) {
            Notifier.show(this, 1, site + ": no areas selected", "Open the app and add an area.");
            return;
        }
        if (m.length() == 0) {
            Notifier.show(this, 1, site + ": no outage found", "Nothing listed for your areas.");
            return;
        }
        String[] labels = {"Tomorrow", "Later", "Today", "Emergency"};
        int[] count = new int[4];
        StringBuilder text = new StringBuilder();
        int shown = 0;
        for (int i = 0; i < m.length(); i++) {
            JSONObject row = m.getJSONObject(i);
            int group = row.getInt("group");
            count[group]++;
            if (shown == i && text.length() < 700) {
                text.append(labels[group]).append(", ").append(row.getString("date")).append(' ')
                        .append(row.getString("time")).append("\nFeeder: ").append(row.getString("feeder"))
                        .append("\nArea: ").append(row.getString("areas")).append("\n\n");
                shown++;
            }
        }
        if (shown < m.length()) text.append('+').append(m.length() - shown).append(" more, open the app");
        StringBuilder title = new StringBuilder(site + ":");
        for (int g = 0; g < 4; g++) {
            if (count[g] > 0) title.append(' ').append(count[g]).append(' ')
                    .append(labels[g].toLowerCase(Locale.US)).append(',');
        }
        title.setLength(title.length() - 1);
        Notifier.show(this, 1, title.toString(), text.toString().trim());
    }

    private void fail(String why) {
        if (!quiet) Notifier.show(this, 1, Prefs.NAMES[discom] + " check FAILED", why);
        save("Checked " + now() + "\nCheck failed: " + why, new JSONArray());
        finish();
    }

    private static String now() {
        return DateFormat.getDateTimeInstance().format(new Date());
    }

    private void save(String status, JSONArray matches) {
        try {
            Prefs.setResult(this, discom,
                    new JSONObject().put("status", status).put("matches", matches).toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void finish() {
        if (again) {
            again = false;
            quiet = againQuiet;
            begin();
        } else {
            running = false;
            Prefs.get(this).edit().putBoolean("checking", false).apply();
            stopSelf();
        }
    }

    private void destroyWeb() {
        if (web != null) { web.destroy(); web = null; }
    }

    @Override public void onTimeout(int startId, int fgsType) { stopSelf(); }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        destroyWeb();
        running = false;
        Prefs.get(this).edit().putBoolean("checking", false).apply();
        if (lock != null && lock.isHeld()) lock.release();
        super.onDestroy();
    }
}
