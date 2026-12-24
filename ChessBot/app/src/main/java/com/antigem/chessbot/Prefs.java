package com.antigem.chessbot;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import com.antigem.chessbot.core.BoardRect;
import com.antigem.chessbot.core.PieceClassifier;

/** Local-only settings and persisted board-theme calibration. */
public final class Prefs {
    public static final String NAME = "chessbot_prefs";
    public static final String KEY_USER_WHITE = "user_white";
    public static final String KEY_THINK_MS = "think_ms";
    public static final String KEY_AUTO_MOVE = "auto_move";
    public static final String KEY_CALIBRATION = "calibration_v3";
    public static final String KEY_BOARD_LEFT = "board_left";
    public static final String KEY_BOARD_TOP = "board_top";
    public static final String KEY_BOARD_SIDE = "board_side";
    public static final String KEY_BOARD_BOTTOM_WHITE = "board_bottom_white";

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static boolean userIsWhite(Context c) { return sp(c).getBoolean(KEY_USER_WHITE, true); }
    public static void setUserWhite(Context c, boolean white) { sp(c).edit().putBoolean(KEY_USER_WHITE, white).apply(); }

    public static int thinkMs(Context c) { return sp(c).getInt(KEY_THINK_MS, 1200); }
    public static void setThinkMs(Context c, int ms) { sp(c).edit().putInt(KEY_THINK_MS, ms).apply(); }

    public static boolean autoMove(Context c) { return sp(c).getBoolean(KEY_AUTO_MOVE, true); }
    public static void setAutoMove(Context c, boolean on) { sp(c).edit().putBoolean(KEY_AUTO_MOVE, on).apply(); }

    public static boolean saveCalibration(Context c, PieceClassifier classifier, BoardRect rect) {
        byte[] data = classifier.exportBytes();
        if (data == null) return false;
        SharedPreferences.Editor ed = sp(c).edit();
        ed.putString(KEY_CALIBRATION, Base64.encodeToString(data, Base64.NO_WRAP));
        if (rect != null) {
            ed.putFloat(KEY_BOARD_LEFT, (float) rect.left);
            ed.putFloat(KEY_BOARD_TOP, (float) rect.top);
            ed.putFloat(KEY_BOARD_SIDE, (float) rect.side);
            ed.putBoolean(KEY_BOARD_BOTTOM_WHITE, classifier.isBottomWhite());
        }
        return ed.commit();
    }

    public static boolean loadCalibration(Context c, PieceClassifier classifier) {
        String b64 = sp(c).getString(KEY_CALIBRATION, "");
        if (b64 == null || b64.isEmpty()) return false;
        try {
            return classifier.importBytes(Base64.decode(b64, Base64.NO_WRAP));
        } catch (Throwable t) {
            return false;
        }
    }

    public static void clearCalibration(Context c) {
        sp(c).edit()
                .remove(KEY_CALIBRATION)
                .remove(KEY_BOARD_LEFT)
                .remove(KEY_BOARD_TOP)
                .remove(KEY_BOARD_SIDE)
                .apply();
    }

    public static BoardRect savedBoard(Context c) {
        SharedPreferences s = sp(c);
        float left = s.getFloat(KEY_BOARD_LEFT, -1f);
        float top = s.getFloat(KEY_BOARD_TOP, -1f);
        float side = s.getFloat(KEY_BOARD_SIDE, -1f);
        if (left < 0 || top < 0 || side < 100) return null;
        return new BoardRect(left, top, side, 0);
    }
}
