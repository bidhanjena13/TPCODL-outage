package com.example.outagealert;

import android.Manifest;
import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

public class MainActivity extends Activity {
    private EditText keyword;
    private Button time;
    private TextView result;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (p, k) -> refresh();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        TextView siteLabel = new TextView(this);
        siteLabel.setText("Website");
        box.addView(siteLabel);
        Spinner site = new Spinner(this);
        ArrayAdapter<String> names = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, Prefs.NAMES);
        names.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        site.setAdapter(names);
        site.setSelection(Prefs.discom(this));
        site.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Prefs.get(MainActivity.this).edit().putInt("discom", position).apply();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        box.addView(site);

        TextView label = new TextView(this);
        label.setText("Keyword");
        box.addView(label);
        keyword = new EditText(this);
        keyword.setSingleLine(true);
        keyword.setText(Prefs.keyword(this));
        box.addView(keyword);

        button(box, "Save keyword", () -> {
            if (save()) Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
        });
        time = button(box, "", () -> new TimePickerDialog(this, (v, h, m) -> {
            Prefs.get(this).edit().putInt("hour", h).putInt("minute", m).apply();
            Scheduler.scheduleNext(this);
        }, Prefs.hour(this), Prefs.minute(this), false).show());
        button(box, "Check now", () -> {
            if (save()) startForegroundService(new Intent(this, CheckService.class));
        });
        button(box, "Battery settings", () ->
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));

        result = new TextView(this);
        result.setTextIsSelectable(true);
        result.setPadding(0, pad, 0, 0);
        box.addView(result);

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

    private Button button(LinearLayout box, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        box.addView(b);
        return b;
    }

    private boolean save() {
        String k = keyword.getText().toString().trim();
        if (k.isEmpty()) { keyword.setError("Enter a keyword"); return false; }
        Prefs.get(this).edit().putString("keyword", k).apply();
        return true;
    }

    private void refresh() {
        int h = Prefs.hour(this);
        time.setText(String.format(Locale.US, "Daily check at %d:%02d %s (tap to change)",
                h % 12 == 0 ? 12 : h % 12, Prefs.minute(this), h < 12 ? "AM" : "PM"));
        result.setText(Prefs.get(this).getString("result", "No check yet."));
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
