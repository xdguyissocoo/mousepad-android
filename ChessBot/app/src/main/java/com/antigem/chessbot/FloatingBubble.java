package com.antigem.chessbot;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Draggable floating chess-bot button. Tap = analyse, long press = stop. */
public class FloatingBubble {
    public interface Listener {
        void onActivate();
        void onClose();
    }

    private final Context context;
    private final WindowManager wm;
    private final Listener listener;
    private FrameLayout root;
    private WindowManager.LayoutParams params;
    private TextView label;
    private View dot;
    private boolean showing = false;

    public FloatingBubble(Context context, WindowManager wm, Listener listener) {
        this.context = context;
        this.wm = wm;
        this.listener = listener;
    }

    public void show() {
        if (root != null && showing) {
            try {
                if (root.isAttachedToWindow()) {
                    root.setVisibility(View.VISIBLE);
                    root.setAlpha(1f);
                    return;
                }
            } catch (Throwable ignored) {}
            try { wm.removeView(root); } catch (Throwable ignored) {}
            root = null;
            showing = false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            throw new IllegalStateException("Allow \"Display over other apps\" for Chess AI, then try again");
        }
        root = new FrameLayout(context);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColors(new int[]{0xFF3A5BE8, 0xFF1B2C8C});
        bg.setOrientation(GradientDrawable.Orientation.TL_BR);
        bg.setStroke(dp(2), 0xEEFFFFFF);
        root.setBackground(bg);
        root.setElevation(dp(10));

        label = new TextView(context);
        label.setText("♞");
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        label.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        label.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.CENTER;
        root.addView(label, lp);

        dot = new View(context);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xFF34C759);
        dotBg.setStroke(dp(1), 0xFFFFFFFF);
        dot.setBackground(dotBg);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(12), dp(12));
        dotLp.gravity = Gravity.TOP | Gravity.END;
        dotLp.topMargin = dp(5);
        dotLp.rightMargin = dp(5);
        root.addView(dot, dotLp);

        int size = dp(58);
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        params = new WindowManager.LayoutParams(size, size, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = dp(14);
        params.y = dp(220);

        root.setOnTouchListener(new TouchHandler());
        try {
            wm.addView(root, params);
        } catch (Throwable t) {
            root = null;
            showing = false;
            throw new IllegalStateException("Android blocked the floating bubble. On Xiaomi/Redmi/POCO enable \"Display pop-up windows while running in the background\".", t);
        }
        showing = true;
        setBusy(false);
    }

    public void setBusy(boolean busy) {
        if (label != null) label.setText(busy ? "…" : "♞");
        if (dot != null) {
            GradientDrawable d = (GradientDrawable) dot.getBackground();
            if (d != null) d.setColor(busy ? 0xFFFFA726 : 0xFF34C759);
        }
    }

    public void hide() {
        if (showing && root != null) root.setVisibility(View.GONE);
    }

    public void remove() {
        if (root != null) {
            try { wm.removeView(root); } catch (Throwable ignored) {}
        }
        root = null;
        showing = false;
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                context.getResources().getDisplayMetrics()));
    }

    private class TouchHandler implements View.OnTouchListener {
        private int startX, startY;
        private float touchX, touchY;
        private long downTime;
        private boolean moved;

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX = params.x;
                    startY = params.y;
                    touchX = event.getRawX();
                    touchY = event.getRawY();
                    downTime = System.currentTimeMillis();
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int dx = Math.round(event.getRawX() - touchX);
                    int dy = Math.round(event.getRawY() - touchY);
                    if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) moved = true;
                    if (moved) {
                        params.x = startX + dx;
                        params.y = startY + dy;
                        try { wm.updateViewLayout(v, params); } catch (Throwable ignored) {}
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    long dt = System.currentTimeMillis() - downTime;
                    if (!moved && dt < 450) {
                        if (listener != null) listener.onActivate();
                    } else if (!moved && dt >= 700) {
                        try { Toast.makeText(context, "Stopping Chess AI", Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
                        if (listener != null) listener.onClose();
                    } else if (moved) {
                        // Save bubble position so it stays where the user put it.
                        context.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE)
                                .edit().putInt("bubble_x", params.x).putInt("bubble_y", params.y).apply();
                    }
                    return true;
            }
            return false;
        }
    }

    public void restorePosition() {
        try {
            android.content.SharedPreferences p = context.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE);
            int x = p.getInt("bubble_x", Integer.MIN_VALUE);
            int y = p.getInt("bubble_y", Integer.MIN_VALUE);
            if (x != Integer.MIN_VALUE && y != Integer.MIN_VALUE && root != null && params != null) {
                params.x = x;
                params.y = y;
                wm.updateViewLayout(root, params);
            }
        } catch (Throwable ignored) {}
    }
}
