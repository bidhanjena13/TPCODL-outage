package com.example.outagealert;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.Filter;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private AutoCompleteTextView area;
    private LinearLayout selected;
    private LinearLayout results;
    private Button time;
    private int pad;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (p, k) -> refresh();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout box = column();
        box.setPadding(pad, pad, pad, pad);

        label(box, "Website", true);
        Spinner site = new Spinner(this);
        ArrayAdapter<String> sites = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, Prefs.NAMES);
        sites.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        site.setAdapter(sites);
        site.setSelection(Prefs.discom(this));
        site.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Prefs.get(MainActivity.this).edit().putInt("discom", position).apply();
                refresh();
                // First visit to a website: fetch its names for the suggestions.
                if (Prefs.known(MainActivity.this, position).isEmpty()) check(true);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        box.addView(site);

        label(box, "Area", true);
        area = new AutoCompleteTextView(this);
        area.setSingleLine(true);
        area.setHint("Type at least 3 letters");
        area.setThreshold(Names.MIN_CHARS);
        area.setAdapter(new Suggestions());
        box.addView(area);
        button(box, "+ Add", this::addArea);

        label(box, "My areas (tap to remove)", true);
        selected = column();
        box.addView(selected);

        time = button(box, "", () -> new TimePickerDialog(this, (v, h, m) -> {
            Prefs.get(this).edit().putInt("hour", h).putInt("minute", m).apply();
            Scheduler.scheduleNext(this);
        }, Prefs.hour(this), Prefs.minute(this), false).show());
        button(box, "Check now", () -> check(false));
        button(box, "Battery settings", () ->
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));

        results = column();
        results.setPadding(0, pad, 0, 0);
        box.addView(results);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(box);
        setContentView(scroll);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        Scheduler.scheduleNext(this);
    }

    private void check(boolean quiet) {
        startForegroundService(new Intent(this, CheckService.class).putExtra(CheckService.QUIET, quiet));
    }

    private void addArea() {
        String name = area.getText().toString().trim();
        if (name.length() < Names.MIN_CHARS) {
            area.setError("Enter at least 3 characters");
            return;
        }
        int discom = Prefs.discom(this);
        List<String> areas = Prefs.areas(this, discom);
        for (String a : areas) {
            if (a.equalsIgnoreCase(name)) { area.setText(""); return; }
        }
        areas.add(name);
        Prefs.setAreas(this, discom, areas);
        area.setText("");
        refresh();
    }

    private void refresh() {
        if (selected == null || results == null || time == null) return;
        int h = Prefs.hour(this);
        time.setText(String.format(Locale.US, "Daily check at %d:%02d %s (tap to change)",
                h % 12 == 0 ? 12 : h % 12, Prefs.minute(this), h < 12 ? "AM" : "PM"));

        int discom = Prefs.discom(this);
        selected.removeAllViews();
        List<String> areas = Prefs.areas(this, discom);
        if (areas.isEmpty()) label(selected, "None yet", false);
        for (String name : areas) {
            button(selected, name + "  ✕", () -> {
                List<String> now = Prefs.areas(this, discom);
                now.remove(name);
                Prefs.setAreas(this, discom, now);
                refresh();
            });
        }
        showResults(discom);
    }

    private void showResults(int discom) {
        results.removeAllViews();
        String saved = Prefs.result(this, discom);
        if (saved.isEmpty()) { label(results, "No check yet.", false); return; }
        try {
            JSONObject r = new JSONObject(saved);
            label(results, r.getString("status"), false);
            JSONArray m = r.getJSONArray("matches");
            String[] headings = {"TOMORROW", "LATER", "TODAY"};
            int last = -1;
            for (int i = 0; i < m.length(); i++) {
                JSONObject row = m.getJSONObject(i);
                int group = row.getInt("group");
                if (group != last) label(results, "\n" + headings[group], true);
                last = group;
                String details = row.getString("details");
                TextView line = label(results, row.getString("date") + " " + row.getString("time")
                        + "\n" + row.getString("feeder") + "  (" + row.getString("areas") + ")", false);
                line.setPadding(0, pad / 2, 0, pad / 2);
                line.setOnClickListener(v -> new AlertDialog.Builder(this)
                        .setMessage(details)
                        .setPositiveButton("Close", null)
                        .show());
            }
        } catch (JSONException e) {
            label(results, "Tap Check now to refresh.", false);
        }
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView label(LinearLayout box, String text, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(t);
        return t;
    }

    private Button button(LinearLayout box, String text, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        box.addView(b);
        return b;
    }

    /** Suggestion list that matches anywhere in a name, ignoring case. */
    private class Suggestions extends ArrayAdapter<String> {
        private final Filter filter = new Filter() {
            @Override protected FilterResults performFiltering(CharSequence typed) {
                List<String> found = Names.suggest(
                        Prefs.known(MainActivity.this, Prefs.discom(MainActivity.this)),
                        typed == null ? "" : typed.toString());
                FilterResults r = new FilterResults();
                r.values = found;
                r.count = found.size();
                return r;
            }

            @SuppressWarnings("unchecked")
            @Override protected void publishResults(CharSequence typed, FilterResults r) {
                clear();
                if (r.values != null) addAll((List<String>) r.values);
                if (r.count > 0) notifyDataSetChanged();
                else notifyDataSetInvalidated();
            }
        };

        Suggestions() {
            super(MainActivity.this, android.R.layout.simple_dropdown_item_1line, new ArrayList<String>());
        }

        @Override public Filter getFilter() { return filter; }
    }

    @Override protected void onResume() {
        super.onResume();
        Prefs.get(this).registerOnSharedPreferenceChangeListener(listener);
        refresh();
    }

    @Override protected void onPause() {
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(listener);
        super.onPause();
    }
}
