package com.antigem.loopmac;

import org.json.JSONObject;

/** One action in a loop. */
final class Step {
    static final int TAP = 0;
    static final int FLASH = 1;
    static final int OPEN = 2;
    static final int WAIT = 3;
    static final int SWIPE = 4;
    static final int LONG_PRESS = 5;
    static final int TEXT = 6;
    static final int MESSAGE = 7;

    static final int FLASH_ON = 0;
    static final int FLASH_OFF = 1;
    static final int FLASH_BLINK = 2;

    int type = WAIT;
    int x = 0;
    int y = 0;
    int x2 = 0;
    int y2 = 0;
    int durationMs = 400;
    int flashMode = FLASH_BLINK;
    int flashMs = 400;
    int waitMs = 500;
    String pkg = "";
    String name = "";
    String text = "";
    int msgCount = 1;
    int msgDelayMs = 200;
    boolean useSendPoint = false;
    int sendX = 0;
    int sendY = 0;

    static Step fromJson(JSONObject o) throws Exception {
        Step s = new Step();
        s.type = o.getInt("type");
        s.x = o.optInt("x", 0);
        s.y = o.optInt("y", 0);
        s.x2 = o.optInt("x2", 0);
        s.y2 = o.optInt("y2", 0);
        s.durationMs = o.optInt("durationMs", 400);
        s.flashMode = o.optInt("flashMode", FLASH_BLINK);
        s.flashMs = o.optInt("flashMs", 400);
        s.waitMs = o.optInt("waitMs", 500);
        s.pkg = o.optString("pkg", "");
        s.name = o.optString("name", "");
        s.text = o.optString("text", "");
        s.msgCount = o.optInt("msgCount", 1);
        s.msgDelayMs = o.optInt("msgDelayMs", 200);
        s.useSendPoint = o.optBoolean("useSendPoint", false);
        s.sendX = o.optInt("sendX", 0);
        s.sendY = o.optInt("sendY", 0);
        return s;
    }

    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("type", type);
        o.put("x", x);
        o.put("y", y);
        o.put("x2", x2);
        o.put("y2", y2);
        o.put("durationMs", durationMs);
        o.put("flashMode", flashMode);
        o.put("flashMs", flashMs);
        o.put("waitMs", waitMs);
        o.put("pkg", pkg);
        o.put("name", name);
        o.put("text", text);
        o.put("msgCount", msgCount);
        o.put("msgDelayMs", msgDelayMs);
        o.put("useSendPoint", useSendPoint);
        o.put("sendX", sendX);
        o.put("sendY", sendY);
        return o;
    }

    String describe() {
        switch (type) {
            case TAP:
                return "Tap  (" + x + ", " + y + ")";
            case FLASH:
                if (flashMode == FLASH_ON) return "Flashlight ON";
                if (flashMode == FLASH_OFF) return "Flashlight OFF";
                return "Flashlight blink  " + flashMs + " ms";
            case OPEN:
                return "Open  " + (name.isEmpty() ? pkg : name);
            case SWIPE:
                return "Swipe  (" + x + "," + y + ") → (" + x2 + "," + y2 + ")  "
                        + durationMs + " ms";
            case LONG_PRESS:
                return "Long press  (" + x + ", " + y + ")  " + durationMs + " ms";
            case TEXT:
                String preview = text.replace("\n", " ");
                if (preview.length() > 24) preview = preview.substring(0, 24) + "…";
                return "Type  “" + preview + "”";
            case MESSAGE:
                String shortText = text.replace("\n", " ");
                if (shortText.length() > 18) shortText = shortText.substring(0, 18) + "…";
                return "Message ×" + msgCount + "  “" + shortText + "”  every " + msgDelayMs + " ms";
            case WAIT:
            default:
                return "Wait  " + waitMs + " ms";
        }
    }
}
