package com.antigem.chessbot;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Lets the user draw a rectangle around the chess board for manual alignment/calibration. */
public class BoardSelectOverlay {
    public interface Listener {
        void onRegion(RectF rect);
        void onCancel();
    }

    private final Context context;
    private final WindowManager wm;
    private final Listener listener;
    private FrameLayout root;
    private DrawView draw;
    private boolean showing = false;

    private static final class DrawView extends View {
        final Paint dim = new Paint();
        final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        float sx, sy, ex, ey;
        boolean active;

        DrawView(Context c) {
            super(c);
            dim.setColor(0x99000000);
            border.setColor(0xFF34C759);
            border.setStyle(Paint.Style.STROKE);
            border.setStrokeWidth(5);
            grid.setColor(0x7734C759);
            grid.setStyle(Paint.Style.STROKE);
            grid.setStrokeWidth(1.5f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!active) return;
            float l = Math.min(sx, ex), t = Math.min(sy, ey);
            float r = Math.max(sx, ex), b = Math.max(sy, ey);
            float W = getWidth(), H = getHeight();
            canvas.drawRect(0, 0, W, t, dim);
            canvas.drawRect(0, b, W, H, dim);
            canvas.drawRect(0, t, l, b, dim);
            canvas.drawRect(r, t, W, b, dim);
            RectF box = new RectF(l, t, r, b);
            canvas.drawRect(box, border);
            float cw = (r - l) / 8f, ch = (b - t) / 8f;
            if (cw > 6 && ch > 6) {
                for (int i = 1; i < 8; i++) {
                    canvas.drawLine(l + i * cw, t, l + i * cw, b, grid);
                    canvas.drawLine(l, t + i * ch, r, t + i * ch, grid);
                }
            }
        }
    }

    public BoardSelectOverlay(Context context, WindowManager wm, Listener listener) {
        this.context = context;
        this.wm = wm;
        this.listener = listener;
    }

    public void show() {
        if (showing) return;
        root = new FrameLayout(context);
        draw = new DrawView(context);
        root.addView(draw, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView hint = new TextView(context);
        hint.setText("Drag around the whole board (square edges)");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        hint.setBackgroundColor(0xDD1B2233);
        hint.setPadding(dp(16), dp(12), dp(16), dp(12));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        hp.gravity = Gravity.TOP;
        root.addView(hint, hp);

        TextView cancel = new TextView(context);
        cancel.setText("Cancel");
        cancel.setTextColor(0xFFFF8A80);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cancel.setBackgroundColor(0xDD1B2233);
        cancel.setPadding(dp(16), dp(10), dp(16), dp(10));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.TOP | Gravity.END;
        cp.topMargin = dp(50);
        cancel.setOnClickListener(v -> {
            remove();
            if (listener != null) listener.onCancel();
        });
        root.addView(cancel, cp);

        draw.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    draw.active = true;
                    draw.sx = draw.ex = event.getRawX();
                    draw.sy = draw.ey = event.getRawY();
                    draw.invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    draw.ex = event.getRawX();
                    draw.ey = event.getRawY();
                    draw.invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    draw.ex = event.getRawX();
                    draw.ey = event.getRawY();
                    draw.invalidate();
                    float l = Math.min(draw.sx, draw.ex), t = Math.min(draw.sy, draw.ey);
                    float r = Math.max(draw.sx, draw.ex), b = Math.max(draw.sy, draw.ey);
                    RectF rect = new RectF(l, t, r, b);
                    remove();
                    if (rect.width() > 120 && rect.height() > 120 && listener != null) {
                        listener.onRegion(rect);
                    } else if (listener != null) {
                        listener.onCancel();
                    }
                    return true;
            }
            return false;
        });

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(root, lp);
            showing = true;
        } catch (Throwable t) {
            CrashLogger.log(context, "BoardSelectOverlay.show", t);
        }
    }

    public void remove() {
        if (root != null) {
            try { wm.removeView(root); } catch (Throwable ignored) {}
        }
        root = null;
        draw = null;
        showing = false;
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                context.getResources().getDisplayMetrics()));
    }
}
