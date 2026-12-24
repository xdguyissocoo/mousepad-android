package com.mousepad.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class Ui {
    public static int c(int c) { return c; }
    public static final int BG = 0xFF0A0A0A;
    public static final int SURFACE = 0xFF141418;
    public static final int SURFACE2 = 0xFF1C1C22;
    public static final int PURPLE = 0xFF6A0DAD;
    public static final int BLUE = 0xFF00D1FF;
    public static final int TEXT = 0xFFF0F0F5;
    public static final int MUTED = 0xFF9A9AA5;
    public static final int DANGER = 0xFFFF5252;
    public static final int GREEN = 0xFF4CAF82;

    public static LinearLayout root(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundColor(BG);
        int p = dp(ctx, 16);
        l.setPadding(p, dp(ctx, 20), p, p);
        return l;
    }

    public static TextView title(Context ctx, String t) {
        TextView v = new TextView(ctx);
        v.setText(t);
        v.setTextColor(TEXT);
        v.setTextSize(24);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    public static TextView subtitle(Context ctx, String t) {
        TextView v = new TextView(ctx);
        v.setText(t);
        v.setTextColor(MUTED);
        v.setTextSize(13);
        v.setPadding(0, dp(ctx,4), 0, dp(ctx,12));
        return v;
    }
    public static TextView label(Context ctx, String t) {
        TextView v = new TextView(ctx);
        v.setText(t);
        v.setTextColor(TEXT);
        v.setTextSize(14);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    public static TextView muted(Context ctx, String t) {
        TextView v = new TextView(ctx);
        v.setText(t);
        v.setTextColor(MUTED);
        v.setTextSize(12);
        return v;
    }

    public static LinearLayout card(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(SURFACE);
        gd.setCornerRadius(dp(ctx, 14));
        gd.setStroke(dp(ctx,1), 0xFF2A2A33);
        l.setBackground(gd);
        int p = dp(ctx, 14);
        l.setPadding(p,p,p,p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 12);
        l.setLayoutParams(lp);
        return l;
    }

    public static Button primaryBtn(Context ctx, String text) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(PURPLE);
        gd.setCornerRadius(dp(ctx, 12));
        b.setBackground(gd);
        b.setPadding(dp(ctx,16), dp(ctx,10), dp(ctx,16), dp(ctx,10));
        return b;
    }
    public static Button blueBtn(Context ctx, String text) {
        Button b = primaryBtn(ctx, text);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0xFF008FB3);
        gd.setCornerRadius(dp(ctx, 12));
        b.setBackground(gd);
        return b;
    }
    public static Button dangerBtn(Context ctx, String text) {
        Button b = primaryBtn(ctx, text);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0xFF8B1E1E);
        gd.setCornerRadius(dp(ctx, 12));
        b.setBackground(gd);
        return b;
    }
    public static Button ghostBtn(Context ctx, String text) {
        Button b = primaryBtn(ctx, text);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(SURFACE2);
        gd.setCornerRadius(dp(ctx, 12));
        gd.setStroke(dp(ctx,1), 0xFF3A3A44);
        b.setBackground(gd);
        b.setTextColor(TEXT);
        return b;
    }

    public static LinearLayout row(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static View space(Context ctx, int hDp) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, hDp)));
        return v;
    }
    public static View hspace(Context ctx, int wDp) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, wDp), 1));
        return v;
    }

    public static int dp(Context ctx, int dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }
}
