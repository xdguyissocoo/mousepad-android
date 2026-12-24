package com.antigem.chessbot;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small overlay card with the suggested move, evaluation and status messages. */
public class ResultCard {
    public interface ActionListener {
        void onAction(String action);
        void onDismiss();
    }

    private final Context context;
    private final WindowManager wm;
    private final ActionListener listener;
    private LinearLayout root;
    private TextView titleText;
    private TextView bodyText;
    private Button actionBtn;
    private boolean showing = false;
    private String currentAction;

    public ResultCard(Context context, WindowManager wm, ActionListener listener) {
        this.context = context;
        this.wm = wm;
        this.listener = listener;
    }

    public void show(String title, String body, boolean loading, String actionLabel, String actionKey) {
        currentAction = actionKey;
        if (root == null) {
            root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xF21B2233);
            bg.setCornerRadius(dp(16));
            bg.setStroke(dp(1), 0x55FFFFFF);
            root.setBackground(bg);
            root.setPadding(dp(16), dp(12), dp(16), dp(12));
            root.setElevation(dp(12));

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);

            titleText = new TextView(context);
            titleText.setTextColor(Color.WHITE);
            titleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            titleText.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            header.addView(titleText, tlp);

            TextView close = new TextView(context);
            close.setText("✕");
            close.setTextColor(0xAABBCCDD);
            close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            close.setPadding(dp(10), dp(2), dp(2), dp(2));
            close.setOnClickListener(v -> {
                hide();
                if (listener != null) listener.onDismiss();
            });
            header.addView(close);

            bodyText = new TextView(context);
            bodyText.setTextColor(0xFFDCE4F5);
            bodyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            bodyText.setLineSpacing(dp(2), 1f);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.topMargin = dp(4);
            root.addView(header);
            root.addView(bodyText, blp);

            actionBtn = new Button(context);
            actionBtn.setAllCaps(false);
            actionBtn.setTextColor(Color.WHITE);
            actionBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            GradientDrawable abg = new GradientDrawable();
            abg.setColor(0xFF2E7CF6);
            abg.setCornerRadius(dp(10));
            actionBtn.setBackground(abg);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.topMargin = dp(8);
            actionBtn.setOnClickListener(v -> {
                if (listener != null) listener.onAction(currentAction);
            });
            root.addView(actionBtn, alp);
        }
        titleText.setText(title);
        bodyText.setText(body == null ? "" : body);
        if (actionLabel == null || actionLabel.isEmpty()) {
            actionBtn.setVisibility(View.GONE);
        } else {
            actionBtn.setText(actionLabel);
            actionBtn.setVisibility(View.VISIBLE);
        }
        if (!showing) {
            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            lp.width = Math.min(dm.widthPixels - dp(28), dp(360));
            lp.x = dp(14);
            lp.y = Math.max(dp(56), dm.heightPixels / 8);
            try {
                wm.addView(root, lp);
                showing = true;
            } catch (Throwable t) {
                CrashLogger.log(context, "ResultCard.show", t);
            }
        }
    }

    public void hide() {
        if (showing && root != null) {
            try { wm.removeView(root); } catch (Throwable ignored) {}
            showing = false;
        }
    }

    public boolean isShowing() { return showing; }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                context.getResources().getDisplayMetrics()));
    }
}
