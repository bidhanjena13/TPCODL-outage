package com.example.outagealert;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Filter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int ALERTS = 0, AREAS = 1, SETTINGS = 2;

    private float dp;
    private LinearLayout headerBar;
    private TextView siteLabel;
    private final ScrollView[] pages = new ScrollView[3];
    private final LinearLayout[] boxes = new LinearLayout[3];
    private final TextView[] tabs = new TextView[3];
    private TextView checkNow;
    private AutoCompleteTextView area;
    private FlowLayout chips;
    private int tab = ALERTS;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (p, k) -> refresh();

    /** Applies the Light / Dark choice from Settings (default: follow the phone). */
    @Override protected void attachBaseContext(Context base) {
        int mode = base.getSharedPreferences("settings", MODE_PRIVATE).getInt("theme", 0);
        if (mode != 0) {
            Configuration c = new Configuration(base.getResources().getConfiguration());
            c.uiMode = (c.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                    | (mode == 2 ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
            base = base.createConfigurationContext(c);
        }
        super.attachBaseContext(base);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        if (b != null) tab = b.getInt("tab", ALERTS);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));

        headerBar = new LinearLayout(this);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setBackgroundColor(getColor(R.color.accent));
        ImageView pin = new ImageView(this);
        pin.setImageResource(R.drawable.ic_pin);
        headerBar.addView(pin, new LinearLayout.LayoutParams(px(30), px(40)));
        LinearLayout names = column();
        names.setPadding(px(10), 0, 0, 0);
        TextView small = text("ODISHA", 11, getColor(R.color.header), true);
        small.setLetterSpacing(0.15f);
        names.addView(small);
        names.addView(text("Outage Alert", 19, getColor(R.color.header), true));
        headerBar.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        siteLabel = text("", 12, getColor(R.color.accent), true);
        siteLabel.setPadding(px(10), px(4), px(10), px(4));
        siteLabel.setBackground(rounded(getColor(R.color.header), 12, 0, 0));
        headerBar.addView(siteLabel);
        root.addView(headerBar, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        for (int i = 0; i < 3; i++) {
            pages[i] = new ScrollView(this);
            boxes[i] = column();
            boxes[i].setPadding(px(12), px(12), px(12), px(88));
            pages[i].addView(boxes[i]);
            content.addView(pages[i], new FrameLayout.LayoutParams(-1, -1));
        }

        checkNow = new TextView(this);
        checkNow.setText("↻  Check now");
        checkNow.setTextSize(14);
        checkNow.setTypeface(Typeface.DEFAULT_BOLD);
        checkNow.setTextColor(0xFF222222);
        checkNow.setPadding(px(18), px(12), px(18), px(12));
        checkNow.setBackground(rounded(getColor(R.color.accent), 28, 0, 0));
        checkNow.setElevation(px(6));
        checkNow.setOnClickListener(v -> startCheck());
        FrameLayout.LayoutParams fab = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        fab.setMargins(0, 0, px(14), px(14));
        content.addView(checkNow, fab);

        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setBackgroundColor(getColor(R.color.tab_bg));
        String[] icons = {"⚡\nAlerts", "📍\nAreas", "⚙\nSettings"};
        for (int i = 0; i < 3; i++) {
            final int index = i;
            tabs[i] = new TextView(this);
            tabs[i].setText(icons[i]);
            tabs[i].setTextSize(12);
            tabs[i].setGravity(Gravity.CENTER);
            tabs[i].setPadding(0, px(8), 0, px(8));
            tabs[i].setOnClickListener(v -> selectTab(index));
            tabBar.addView(tabs[i], new LinearLayout.LayoutParams(0, -2, 1f));
        }
        root.addView(tabBar, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
        // The app draws behind the system bars on new Android versions, so leave room for them.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            headerBar.setPadding(px(14), px(10) + insets.getSystemWindowInsetTop(), px(14), px(10));
            v.setPadding(0, 0, 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        root.requestApplyInsets();

        buildAreasPage();
        pullToRefresh(pages[ALERTS]);
        selectTab(tab);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        Scheduler.scheduleNext(this);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    // ---------------------------------------------------------------- tabs

    private void selectTab(int index) {
        tab = index;
        for (int i = 0; i < 3; i++) {
            pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            tabs[i].setTextColor(getColor(i == index ? R.color.tab_on : R.color.tab_off));
            tabs[i].setTypeface(i == index ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        checkNow.setVisibility(index == ALERTS ? View.VISIBLE : View.GONE);
        refresh();
    }

    private void refresh() {
        if (boxes[ALERTS] == null) return;
        int discom = Prefs.discom(this);
        siteLabel.setText(Prefs.NAMES[discom]);
        showAlerts(discom);
        showChips(discom);
        showSettings();
    }

    private void startCheck() {
        Toast.makeText(this, "Checking…", Toast.LENGTH_SHORT).show();
        startForegroundService(new Intent(this, CheckService.class));
    }

    /** Dragging the Alerts page down from the top starts a check. */
    private void pullToRefresh(ScrollView page) {
        final float need = 90 * dp;
        page.setOnTouchListener(new View.OnTouchListener() {
            float startY;
            boolean pulled;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = e.getY();
                        pulled = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (page.getScrollY() == 0 && e.getY() - startY > need) pulled = true;
                        break;
                    case MotionEvent.ACTION_UP:
                        if (pulled) startCheck();
                        pulled = false;
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }

    // -------------------------------------------------------------- alerts

    private void showAlerts(int discom) {
        LinearLayout box = boxes[ALERTS];
        box.removeAllViews();
        boolean checking = Prefs.get(this).getBoolean("checking", false);
        String saved = Prefs.result(this, discom);
        String status = "No check yet for " + Prefs.NAMES[discom] + ". Tap Check now.";
        JSONArray matches = new JSONArray();
        if (!saved.isEmpty()) {
            try {
                JSONObject r = new JSONObject(saved);
                status = r.getString("status");
                matches = r.getJSONArray("matches");
                if (matches.length() > 0) status += "\n" + matches.length() + " outage(s) found for your areas";
            } catch (JSONException e) {
                status = "Tap Check now to refresh.";
            }
        }
        if (checking) status = "⏳ Checking the website…\n" + status;
        boolean bad = status.contains("failed");
        TextView box1 = text(status, 12, getColor(bad ? R.color.bad_text : R.color.ok_text), false);
        box1.setPadding(px(12), px(10), px(12), px(10));
        box1.setBackground(rounded(getColor(bad ? R.color.bad_bg : R.color.ok_bg), 12, 0, 0));
        box.addView(box1, margins(0, 0, 0, 6));
        TextView hint = text("↓ pull down to refresh", 11, getColor(R.color.muted), false);
        hint.setGravity(Gravity.CENTER);
        box.addView(hint, margins(0, 0, 0, 4));

        String[] headings = {"TOMORROW", "LATER", "TODAY", "EMERGENCY (today)"};
        int[] bands = {R.color.band_tomorrow, R.color.band_later, R.color.band_today, R.color.band_emergency};
        int last = -1;
        try {
            for (int i = 0; i < matches.length(); i++) {
                JSONObject row = matches.getJSONObject(i);
                int group = row.getInt("group");
                if (group != last) {
                    TextView h = text(headings[group], 11, getColor(R.color.muted), true);
                    box.addView(h, margins(0, 12, 0, 6));
                }
                last = group;
                box.addView(card(row, getColor(bands[group])), margins(0, 0, 0, 8));
            }
        } catch (JSONException e) {
            box.addView(text("Could not read the saved result. Tap Check now.", 12, getColor(R.color.muted), false));
        }
    }

    private View card(JSONObject row, int band) throws JSONException {
        LinearLayout card = new LinearLayout(this);
        card.setBackground(rounded(getColor(R.color.card), 8, 0, 0));
        card.setElevation(px(1));
        View stripe = new View(this);
        stripe.setBackgroundColor(band);
        card.addView(stripe, new LinearLayout.LayoutParams(px(6), -1));

        LinearLayout inner = column();
        inner.setPadding(px(12), px(10), px(12), px(10));
        TextView head = text(row.getString("date") + " · " + row.getString("time"), 14,
                getColor(R.color.text), true);
        inner.addView(head);
        inner.addView(text(row.getString("feeder") + " · " + row.getString("areas"), 12,
                getColor(R.color.muted), false));
        TextView more = text("▾ tap for details", 11, getColor(R.color.muted), false);
        inner.addView(more);
        TextView details = text(row.getString("details"), 11, getColor(R.color.text), false);
        details.setPadding(0, px(8), 0, 0);
        details.setVisibility(View.GONE);
        details.setTextIsSelectable(true);
        inner.addView(details);
        card.setOnClickListener(v -> {
            boolean open = details.getVisibility() == View.VISIBLE;
            details.setVisibility(open ? View.GONE : View.VISIBLE);
            more.setText(open ? "▾ tap for details" : "▴ hide details");
        });
        card.addView(inner, new LinearLayout.LayoutParams(0, -2, 1f));
        return card;
    }

    // --------------------------------------------------------------- areas

    private void buildAreasPage() {
        LinearLayout box = boxes[AREAS];
        box.addView(text("Website", 12, getColor(R.color.text), true));
        Spinner site = new Spinner(this);
        ArrayAdapter<String> sites = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, Prefs.NAMES);
        sites.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        site.setAdapter(sites);
        site.setSelection(Prefs.discom(this));
        site.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (Prefs.discom(MainActivity.this) != position) {
                    Prefs.get(MainActivity.this).edit().putInt("discom", position).apply();
                }
                refresh();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        box.addView(site, margins(0, 0, 0, 8));

        box.addView(text("Add area", 12, getColor(R.color.text), true));
        area = new AutoCompleteTextView(this);
        area.setSingleLine(true);
        area.setHint("Type at least 3 letters");
        area.setThreshold(Names.MIN_CHARS);
        area.setAdapter(new Suggestions());
        area.setImeOptions(EditorInfo.IME_ACTION_DONE);
        area.setOnEditorActionListener((v, action, event) -> { addArea(); return true; });
        box.addView(area);
        box.addView(text("Tip: a shorter word (e.g. \"sund\") also catches spelling variants.", 11,
                getColor(R.color.muted), false), margins(0, 2, 0, 6));
        TextView add = pill("+ Add", this::addArea);
        box.addView(add, margins(0, 0, 0, 12));

        box.addView(text("My areas (tap ✕ or swipe to remove)", 12, getColor(R.color.text), true));
        chips = new FlowLayout(this);
        box.addView(chips, margins(0, 6, 0, 0));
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

    private void showChips(int discom) {
        chips.removeAllViews();
        List<String> areas = Prefs.areas(this, discom);
        if (areas.isEmpty()) {
            chips.addView(text("None yet for " + Prefs.NAMES[discom], 12, getColor(R.color.muted), false));
        }
        for (String name : areas) {
            chips.addView(chip(name, () -> {
                List<String> now = Prefs.areas(this, discom);
                now.remove(name);
                Prefs.setAreas(this, discom, now);
                refresh();
            }));
        }
    }

    private TextView chip(String name, Runnable remove) {
        TextView t = text(name + "  ✕", 13, getColor(R.color.text), false);
        t.setPadding(px(12), px(7), px(12), px(7));
        t.setBackground(rounded(getColor(R.color.chip_bg), 16, 1, getColor(R.color.accent)));
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        t.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            boolean dragging;
            @Override public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX() - downX;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(dx) > slop) {
                            dragging = true;
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                            v.setTranslationX(dx);
                            v.setAlpha(Math.max(0.2f, 1f - Math.abs(dx) / (v.getWidth() * 1.5f)));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (dragging && Math.abs(dx) > v.getWidth() * 0.5f) remove.run();
                        else if (!dragging && e.getX() > v.getWidth() * 0.6f) remove.run();
                        else reset(v);
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        reset(v);
                        return true;
                    default:
                        return false;
                }
            }
            private void reset(View v) { v.animate().translationX(0).alpha(1f).setDuration(150).start(); }
        });
        return t;
    }

    // ------------------------------------------------------------ settings

    private void showSettings() {
        LinearLayout box = boxes[SETTINGS];
        box.removeAllViews();
        String site = Prefs.NAMES[Prefs.discom(this)] + " only";
        row(box, "Evening check", fmt(Prefs.hour(this), Prefs.minute(this)) + " · " + site, "Change",
                () -> new TimePickerDialog(this, (v, hh, mm) -> {
                    Prefs.get(this).edit().putInt("hour", hh).putInt("minute", mm).apply();
                    Scheduler.scheduleNext(this);
                }, Prefs.hour(this), Prefs.minute(this), false).show());
        boolean am = Prefs.morningOn(this);
        row(box, "Morning check", (am ? "On" : "Off") + " · catches emergency outages",
                am ? "Turn off" : "Turn on", () -> {
                    Prefs.get(this).edit().putBoolean("am_on", !am).apply();
                    Scheduler.scheduleNext(this);
                });
        if (am) {
            row(box, "Morning check time", fmt(Prefs.morningHour(this), Prefs.morningMinute(this)), "Change",
                    () -> new TimePickerDialog(this, (v, hh, mm) -> {
                        Prefs.get(this).edit().putInt("am_hour", hh).putInt("am_minute", mm).apply();
                        Scheduler.scheduleNext(this);
                    }, Prefs.morningHour(this), Prefs.morningMinute(this), false).show());
        }
        String[] themes = {"Follow phone", "Light", "Dark"};
        int mode = Prefs.get(this).getInt("theme", 0);
        row(box, "Theme", themes[mode], "Change", () ->
                new AlertDialog.Builder(this).setItems(themes, (d, which) -> {
                    Prefs.get(this).edit().putInt("theme", which).apply();
                    recreate();
                }).show());
        row(box, "Battery", "Set to unrestricted so the daily check runs", "Open", () ->
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        row(box, "Notifications", "Allow alerts from this app", "Open", () ->
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));
    }

    private static String fmt(int h, int m) {
        return String.format(Locale.US, "%d:%02d %s", h % 12 == 0 ? 12 : h % 12, m, h < 12 ? "AM" : "PM");
    }

    private void row(LinearLayout box, String name, String sub, String button, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(12), px(12), px(12), px(12));
        row.setBackground(rounded(getColor(R.color.card), 12, 0, 0));
        LinearLayout labels = column();
        labels.addView(text(name, 14, getColor(R.color.text), true));
        labels.addView(text(sub, 12, getColor(R.color.muted), false));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(pill(button, action));
        box.addView(row, margins(0, 0, 0, 8));
    }

    // ------------------------------------------------------------- helpers

    private int px(float v) { return Math.round(v * dp); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView pill(String s, Runnable action) {
        TextView t = text(s, 13, getColor(R.color.button_text), true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(16), px(9), px(16), px(9));
        t.setBackground(rounded(getColor(R.color.button), 18, 0, 0));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private GradientDrawable rounded(int fill, float radiusDp, int strokeDp, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(px(radiusDp));
        if (strokeDp > 0) d.setStroke(px(strokeDp), stroke);
        return d;
    }

    private LinearLayout.LayoutParams margins(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(px(l), px(t), px(r), px(b));
        return p;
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
