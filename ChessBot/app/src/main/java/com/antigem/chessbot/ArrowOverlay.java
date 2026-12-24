package com.antigem.chessbot;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PointF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;

/** Non-interactive full-screen overlay drawing the suggested move as an arrow. */
public class ArrowOverlay {
    private final Context context;
    private final WindowManager wm;
    private final DrawView view;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean showing = false;

    private static final class DrawView extends View {
        final Paint fromPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint toPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint headPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        PointF from, to;
        float cell;

        DrawView(Context c) {
            super(c);
            fromPaint.setColor(0x664FC3F7);
            toPaint.setColor(0x6634C759);
            linePaint.setColor(0xEE2E7CF6);
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            headPaint.setColor(0xEE2E7CF6);
            headPaint.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (from == null || to == null || cell < 4) return;
            float half = cell * 0.5f;
            canvas.drawRect(from.x - half, from.y - half, from.x + half, from.y + half, fromPaint);
            canvas.drawRect(to.x - half, to.y - half, to.x + half, to.y + half, toPaint);
            float dx = to.x - from.x, dy = to.y - from.y;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 2) return;
            float ux = dx / len, uy = dy / len;
            float endX = to.x - ux * cell * 0.18f, endY = to.y - uy * cell * 0.18f;
            float startX = from.x + ux * cell * 0.14f, startY = from.y + uy * cell * 0.14f;
            linePaint.setStrokeWidth(Math.max(6f, cell * 0.13f));
            canvas.drawLine(startX, startY, endX, endY, linePaint);
            float headLen = Math.max(16f, cell * 0.34f);
            float headW = Math.max(10f, cell * 0.22f);
            float bx = endX - ux * headLen, by = endY - uy * headLen;
            float px = -uy * headW, py = ux * headW;
            android.graphics.Path p = new android.graphics.Path();
            p.moveTo(endX, endY);
            p.lineTo(bx + px, by + py);
            p.lineTo(bx - px, by - py);
            p.close();
            canvas.drawPath(p, headPaint);
        }
    }

    public ArrowOverlay(Context context, WindowManager wm) {
        this.context = context;
        this.wm = wm;
        this.view = new DrawView(context);
    }

    public void show(PointF from, PointF to, float cell, long autoHideMs) {
        handler.removeCallbacksAndMessages(null);
        view.from = from;
        view.to = to;
        view.cell = cell;
        view.invalidate();
        if (!showing) {
            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
            try {
                wm.addView(view, lp);
                showing = true;
            } catch (Throwable t) {
                CrashLogger.log(context, "ArrowOverlay.show", t);
                return;
            }
        }
        if (autoHideMs > 0) handler.postDelayed(this::hide, autoHideMs);
    }

    public void hide() {
        handler.removeCallbacksAndMessages(null);
        if (showing) {
            try { wm.removeView(view); } catch (Throwable ignored) {}
            showing = false;
        }
    }
}
