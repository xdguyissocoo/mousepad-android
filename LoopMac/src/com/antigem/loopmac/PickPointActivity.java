package com.antigem.loopmac;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** A transparent full-screen page: the next tap becomes a tap step's coordinates. */
public class PickPointActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.parseColor("#22000000")));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        TextView hint = new TextView(this);
        hint.setText("Tap anywhere to set the point");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(16);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        hint.setPadding(pad, pad, pad, pad);
        hint.setBackgroundColor(Color.parseColor("#AA202124"));
        root.addView(hint);
        root.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    Intent data = new Intent();
                    data.putExtra("x", Math.round(event.getRawX()));
                    data.putExtra("y", Math.round(event.getRawY()));
                    setResult(RESULT_OK, data);
                    finish();
                    return true;
                }
                return false;
            }
        });
        setContentView(root);
        Toast.makeText(this, "Tap the screen to capture a point", Toast.LENGTH_SHORT).show();
    }
}
