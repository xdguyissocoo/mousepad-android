package com.mousepad.app;

import android.inputmethodservice.InputMethodService;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Optional companion keyboard for LINKCTRL. When selected as the phone's active
 * input method, the PC can type text and send key events into any focused app
 * without granting Accessibility window-content access.
 */
public class LcKeyboardService extends InputMethodService {
    public static volatile LcKeyboardService instance;
    public static LcKeyboardService getInstance() { return instance; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
    }

    @Override public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    public boolean commit(String text) {
        if (text == null || text.isEmpty()) return false;
        android.view.inputmethod.InputConnection ic = getCurrentInputConnection();
        if (ic == null) return false;
        return ic.commitText(text, 1);
    }

    public boolean sendKey(int keyCode) {
        android.view.inputmethod.InputConnection ic = getCurrentInputConnection();
        if (ic == null) return false;
        long now = System.currentTimeMillis();
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
        return true;
    }

    @Override public View onCreateInputView() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Ui.SURFACE);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        TextView label = new TextView(this);
        label.setText("LINKCTRL Keyboard • type from PC");
        label.setTextColor(Ui.BLUE);
        label.setTextSize(13);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        label.setLayoutParams(lp);
        bar.addView(label);
        Button hide = new Button(this);
        hide.setText("Hide");
        hide.setAllCaps(false);
        hide.setTextColor(Ui.TEXT);
        hide.setBackgroundColor(Ui.SURFACE2);
        hide.setOnClickListener(v -> requestHideSelf(0));
        bar.addView(hide);
        return bar;
    }
}
