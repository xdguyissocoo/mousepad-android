package com.antigem.loopmac;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

/** A saved, reusable sequence with its timing settings. */
final class Macro {
    String name = "New macro";
    ArrayList<Step> steps = new ArrayList<Step>();
    int loops = 0;
    int delay = 500;
    int jitter = 0;
    int speed = 1;

    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", name);
        o.put("loops", loops);
        o.put("delay", delay);
        o.put("jitter", jitter);
        o.put("speed", speed);
        JSONArray arr = new JSONArray();
        for (Step s : steps) arr.put(s.toJson());
        o.put("steps", arr);
        return o;
    }

    static Macro fromJson(JSONObject o) throws Exception {
        Macro m = new Macro();
        m.name = o.optString("name", "Imported macro");
        m.loops = o.optInt("loops", 0);
        m.delay = o.optInt("delay", 500);
        m.jitter = o.optInt("jitter", 0);
        m.speed = o.optInt("speed", 1);
        JSONArray arr = o.optJSONArray("steps");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                m.steps.add(Step.fromJson(arr.getJSONObject(i)));
            }
        }
        return m;
    }
}
