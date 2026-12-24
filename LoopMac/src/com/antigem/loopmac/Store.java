package com.antigem.loopmac;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Shared settings between the editor activity and the background service. */
final class Store {
    private static final String PREF = "loopmac";

    private Store() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static String get(Context c, String key, String def) {
        return prefs(c).getString(key, def);
    }

    static int getInt(Context c, String key, int def) {
        return prefs(c).getInt(key, def);
    }

    static boolean getBool(Context c, String key, boolean def) {
        return prefs(c).getBoolean(key, def);
    }

    static void put(Context c, String key, String value) {
        prefs(c).edit().putString(key, value).apply();
    }

    static void putInt(Context c, String key, int value) {
        prefs(c).edit().putInt(key, value).apply();
    }

    static void putBool(Context c, String key, boolean value) {
        prefs(c).edit().putBoolean(key, value).apply();
    }

    static ArrayList<Step> loadSteps(Context c) {
        ArrayList<Step> steps = new ArrayList<Step>();
        try {
            String raw = get(c, "steps", "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                steps.add(Step.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
        }
        return steps;
    }

    static void saveSteps(Context c, List<Step> steps) {
        JSONArray arr = new JSONArray();
        try {
            for (Step s : steps) arr.put(s.toJson());
        } catch (Exception ignored) {
        }
        put(c, "steps", arr.toString());
    }

    static ArrayList<Macro> loadMacros(Context c) {
        ArrayList<Macro> macros = new ArrayList<Macro>();
        try {
            JSONArray arr = new JSONArray(get(c, "macros", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                macros.add(Macro.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
        }
        return macros;
    }

    static void saveMacros(Context c, List<Macro> macros) {
        JSONArray arr = new JSONArray();
        try {
            for (Macro m : macros) arr.put(m.toJson());
        } catch (Exception ignored) {
        }
        put(c, "macros", arr.toString());
    }
}
