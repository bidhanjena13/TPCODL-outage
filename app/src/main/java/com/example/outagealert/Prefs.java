package com.example.outagealert;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static SharedPreferences get(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
    static String keyword(Context c) { return get(c).getString("keyword", "soubh"); }
    static int hour(Context c) { return get(c).getInt("hour", 18); }
    static int minute(Context c) { return get(c).getInt("minute", 0); }
}
