package com.example.outagealert;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/** Plain Java helpers for the area name lists. */
final class Names {
    static final int MIN_CHARS = 3;
    private static final int MAX_SUGGESTIONS = 50;

    /** Names starting with the typed text come first, then names containing it. Case is ignored. */
    static List<String> suggest(List<String> all, String typed) {
        String key = typed.trim().toLowerCase(Locale.ROOT);
        List<String> starts = new ArrayList<>();
        List<String> contains = new ArrayList<>();
        if (key.length() < MIN_CHARS) return starts;
        for (String name : all) {
            int at = name.toLowerCase(Locale.ROOT).indexOf(key);
            if (at == 0) starts.add(name);
            else if (at > 0) contains.add(name);
        }
        starts.addAll(contains);
        return starts.size() > MAX_SUGGESTIONS
                ? new ArrayList<>(starts.subList(0, MAX_SUGGESTIONS)) : starts;
    }

    /** Joins two lists, sorted, without repeats that differ only in capitals. */
    static List<String> merge(Collection<String> old, Collection<String> found) {
        TreeMap<String, String> map = new TreeMap<>();
        for (String s : old) map.put(s.toLowerCase(Locale.ROOT), s);
        for (String s : found) {
            String key = s.toLowerCase(Locale.ROOT);
            if (!map.containsKey(key)) map.put(key, s);
        }
        return new ArrayList<>(map.values());
    }
}
