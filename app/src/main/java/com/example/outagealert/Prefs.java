package com.example.outagealert;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class Prefs {
    static final String[] NAMES = {"TPCODL", "TPNODL", "TPWODL", "TPSODL"};
    private static final String[] CODES = {"CODL", "NODL", "WODL", "SODL"};

    static SharedPreferences get(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
    static int discom(Context c) { return get(c).getInt("discom", 0); }
    static String url(int discom) {
        return "https://kavach.tpodisha.com/Reports/PSDCases?discom=" + CODES[discom];
    }
    static int hour(Context c) { return get(c).getInt("hour", 18); }
    static int minute(Context c) { return get(c).getInt("minute", 0); }

    /** Optional morning check, on by default at 8:00 AM, for same-day emergency outages. */
    static boolean morningOn(Context c) { return get(c).getBoolean("am_on", true); }
    static int morningHour(Context c) { return get(c).getInt("am_hour", 8); }
    static int morningMinute(Context c) { return get(c).getInt("am_minute", 0); }

    /** The areas the user selected, kept separately for each website. */
    static List<String> areas(Context c, int discom) { return list(c, "areas_" + CODES[discom]); }
    static void setAreas(Context c, int discom, List<String> v) { put(c, "areas_" + CODES[discom], v); }

    /** Every name seen on a website so far, used for suggestions. */
    static List<String> known(Context c, int discom) {
        List<String> stored = list(c, "known_" + CODES[discom]);
        String flag = "starter3_" + CODES[discom];
        if (get(c).getBoolean(flag, false)) return stored;
        // First use of this version: add the built-in starter names once.
        List<String> merged = Names.merge(stored, starter(c, discom));
        setKnown(c, discom, merged);
        get(c).edit().putBoolean(flag, true).apply();
        return merged;
    }

    private static List<String> starter(Context c, int discom) {
        List<String> out = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                c.getAssets().open("starter_" + CODES[discom] + ".txt"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (!line.trim().isEmpty()) out.add(line.trim());
            }
        } catch (IOException ignored) {
            // No starter list: names are learned from the website instead.
        }
        return out;
    }
    static void setKnown(Context c, int discom, List<String> v) { put(c, "known_" + CODES[discom], v); }

    static String result(Context c, int discom) { return get(c).getString("result_" + CODES[discom], ""); }
    static void setResult(Context c, int discom, String json) {
        get(c).edit().putString("result_" + CODES[discom], json).apply();
    }

    private static List<String> list(Context c, String key) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(get(c).getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (JSONException ignored) {
            // A damaged list is treated as empty.
        }
        return out;
    }
    private static void put(Context c, String key, List<String> v) {
        get(c).edit().putString(key, new JSONArray(v).toString()).apply();
    }
}
