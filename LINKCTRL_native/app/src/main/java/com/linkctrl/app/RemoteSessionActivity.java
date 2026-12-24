package com.linkctrl.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class RemoteSessionActivity extends Activity implements LinkCtrlService.Listener {
    private LinkCtrlService svc;
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView status, logView, phoneStatus, phoneLinkView;
    private EditText input;
    private View touchPad;
    private static final int REQ_PROJECTION = 4401;
    private final StringBuilder logBuf = new StringBuilder();
    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) { svc = ((LinkCtrlService.LocalBinder) binder).get(); svc.setListener(RemoteSessionActivity.this); refresh(); }
        @Override public void onServiceDisconnected(ComponentName name) { svc = null; }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.root(this); sv.addView(root);
        root.addView(Ui.title(this, "Remote Session"));
        root.addView(Ui.subtitle(this, "Local secure session. Send controls/messages. Owner can kick anytime."));

        LinearLayout sCard = Ui.card(this);
        status = Ui.label(this, "Not connected");
        sCard.addView(status);
        TextView hint = Ui.muted(this, "This native build provides a working local control channel (tap/text/keys) + notifications + kick. Full screen mirroring requires the desktop/agent companion.");
        hint.setPadding(0, Ui.dp(this,6),0,0); sCard.addView(hint);
        root.addView(sCard);

        LinearLayout padCard = Ui.card(this);
        padCard.addView(Ui.label(this, "Touch Pad (sends tap coordinates)"));
        touchPad = new View(this);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 220));
        plp.topMargin = Ui.dp(this,10);
        touchPad.setLayoutParams(plp);
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setColor(0xFF101016); gd.setCornerRadius(Ui.dp(this,12)); gd.setStroke(Ui.dp(this,1), 0xFF6A0DAD);
        touchPad.setBackground(gd);
        touchPad.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_DOWN || ev.getAction() == MotionEvent.ACTION_MOVE) {
                float x = ev.getX() / Math.max(1, v.getWidth());
                float y = ev.getY() / Math.max(1, v.getHeight());
                if (svc != null && svc.isConnected()) svc.sendRemoteTap(x, y);
                status.setText("Tap sent: " + Math.round(x*100) + "% , " + Math.round(y*100) + "%");
            }
            return true;
        });
        padCard.addView(touchPad);
        LinearLayout nav = Ui.row(this);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        Button back = Ui.ghostBtn(this, "Back"); back.setLayoutParams(nlp); back.setOnClickListener(v -> { if (svc!=null) svc.sendRemoteBack(); addLog("Sent BACK"); });
        Button home = Ui.ghostBtn(this, "Home"); LinearLayout.LayoutParams nlp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1); nlp2.leftMargin = Ui.dp(this,8);
        home.setLayoutParams(nlp2); home.setOnClickListener(v -> { if (svc!=null) svc.sendRemoteHome(); addLog("Sent HOME"); });
        nav.addView(back); nav.addView(home);
        LinearLayout.LayoutParams navlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        navlp.topMargin = Ui.dp(this,10); nav.setLayoutParams(navlp);
        padCard.addView(nav);
        root.addView(padCard);

        LinearLayout pcCard = Ui.card(this);
        pcCard.addView(Ui.label(this, "View & Control PC Screen (same Wi-Fi)"));
        TextView pcHint = Ui.muted(this, "On the LINKCTRL PC app, copy the Phone control link/token shown. Paste it here to open live screen control in your browser.");
        pcHint.setPadding(0, Ui.dp(this,6),0,Ui.dp(this,8)); pcCard.addView(pcHint);
        final EditText pcLink = new EditText(this); pcLink.setHint("http://192.168.x.x:17832/?token=123456"); pcLink.setTextColor(Ui.TEXT); pcLink.setHintTextColor(Ui.MUTED);
        pcCard.addView(pcLink);
        Button openPc = Ui.blueBtn(this, "Open PC Screen (Full Screen)");
        openPc.setOnClickListener(v -> openPcLink(pcLink));
        LinearLayout.LayoutParams oplp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT); oplp.topMargin=Ui.dp(this,8); openPc.setLayoutParams(oplp);
        pcCard.addView(openPc);
        TextView pcHint2 = Ui.muted(this, "Opens only the PC screen in full screen (no extra controls).");
        pcHint2.setPadding(0, Ui.dp(this,8),0,0); pcCard.addView(pcHint2);
        root.addView(pcCard);

        LinearLayout phoneCard = Ui.card(this);
        phoneCard.addView(Ui.label(this, "Let PC Control This Phone (reverse)"));
        phoneStatus = Ui.muted(this, "Stopped. Start to share your phone screen with a PC on the same Wi-Fi.");
        phoneStatus.setPadding(0, Ui.dp(this,6),0,Ui.dp(this,8));
        phoneCard.addView(phoneStatus);
        phoneLinkView = Ui.muted(this, "");
        phoneLinkView.setTextColor(Ui.BLUE);
        phoneLinkView.setTextIsSelectable(true);
        phoneCard.addView(phoneLinkView);
        Button startPhone = Ui.primaryBtn(this, "Start Phone Screen Sharing");
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        splp.topMargin = Ui.dp(this,10); startPhone.setLayoutParams(splp);
        startPhone.setOnClickListener(v -> startPhoneControl());
        phoneCard.addView(startPhone);
        LinearLayout phoneBtns = Ui.row(this);
        Button axBtn = Ui.ghostBtn(this, "Accessibility On/Off");
        Button copyPhone = Ui.ghostBtn(this, "Copy Phone Link");
        LinearLayout.LayoutParams pb1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        LinearLayout.LayoutParams pb2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1); pb2.leftMargin = Ui.dp(this,8);
        axBtn.setLayoutParams(pb1); copyPhone.setLayoutParams(pb2);
        axBtn.setOnClickListener(v -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            catch (Exception e) { Toast.makeText(this, "Cannot open settings", Toast.LENGTH_SHORT).show(); }
        });
        copyPhone.setOnClickListener(v -> {
            String link = PhoneScreenServerService.getLink();
            if (link.isEmpty()) { Toast.makeText(this, "Start phone screen sharing first", Toast.LENGTH_SHORT).show(); return; }
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("LINKCTRL Phone Link", link));
                Toast.makeText(this, "Phone link copied. Paste it into LINKCTRL Desktop on your PC.", Toast.LENGTH_LONG).show();
            } catch (Exception e) { Toast.makeText(this, "Copy failed", Toast.LENGTH_SHORT).show(); }
        });
        phoneBtns.addView(axBtn); phoneBtns.addView(copyPhone);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pblp.topMargin = Ui.dp(this,8); phoneBtns.setLayoutParams(pblp);
        phoneCard.addView(phoneBtns);

        LinearLayout kbBtns = Ui.row(this);
        Button kbOn = Ui.ghostBtn(this, "Enable Keyboard");
        Button kbPick = Ui.ghostBtn(this, "Select Keyboard");
        kbOn.setLayoutParams(pb1); kbPick.setLayoutParams(pb2);
        kbOn.setOnClickListener(v -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)); }
            catch (Exception e) { Toast.makeText(this, "Cannot open keyboard settings", Toast.LENGTH_SHORT).show(); }
        });
        kbPick.setOnClickListener(v -> {
            try {
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                imm.showInputMethodPicker();
            } catch (Exception e) { Toast.makeText(this, "Cannot open keyboard picker", Toast.LENGTH_SHORT).show(); }
        });
        kbBtns.addView(kbOn); kbBtns.addView(kbPick);
        LinearLayout.LayoutParams kblp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kblp.topMargin = Ui.dp(this,8); kbBtns.setLayoutParams(kblp);
        phoneCard.addView(kbBtns);
        Button stopPhone = Ui.dangerBtn(this, "Stop Phone Control / Revoke Token");
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this,8); stopPhone.setLayoutParams(stlp);
        stopPhone.setOnClickListener(v -> {
            PhoneScreenServerService.stopControl();
            refreshPhoneControl();
            Toast.makeText(this, "Phone control stopped. Token revoked.", Toast.LENGTH_SHORT).show();
        });
        phoneCard.addView(stopPhone);
        TextView phoneHint = Ui.muted(this, "Choose 'Entire screen' when Android asks what to share. Enable LINKCTRL Accessibility for mouse taps/swipes/Back/Home, and select 'LINKCTRL Keyboard' in Android Keyboard settings to type from your PC keyboard. Auto-stops after 10 minutes. Same Wi-Fi + token only.");
        phoneHint.setPadding(0, Ui.dp(this,8),0,0); phoneCard.addView(phoneHint);
        root.addView(phoneCard);

        LinearLayout msgCard = Ui.card(this);
        msgCard.addView(Ui.label(this, "Send Text / Command"));
        input = new EditText(this); input.setHint("Type message or remote text...");
        input.setTextColor(Ui.TEXT); input.setHintTextColor(Ui.MUTED);
        msgCard.addView(input);
        LinearLayout row = Ui.row(this);
        Button send = Ui.primaryBtn(this, "Send Text"); send.setOnClickListener(v -> sendText());
        Button chat = Ui.blueBtn(this, "Send Chat"); chat.setOnClickListener(v -> sendChat());
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1); b2.leftMargin=Ui.dp(this,8);
        send.setLayoutParams(b1); chat.setLayoutParams(b2); row.addView(send); row.addView(chat);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT); rlp.topMargin=Ui.dp(this,8); row.setLayoutParams(rlp);
        msgCard.addView(row);
        root.addView(msgCard);

        LinearLayout logCard = Ui.card(this);
        logCard.addView(Ui.label(this, "Session Log"));
        logView = Ui.muted(this, "No events yet.");
        logView.setPadding(0, Ui.dp(this,8), 0, 0);
        logCard.addView(logView);
        Button kick = Ui.dangerBtn(this, "Kick Stranger / Disconnect");
        kick.setOnClickListener(v -> { if (svc!=null) { svc.kick("Kicked by owner"); Toast.makeText(this,"Kicked",Toast.LENGTH_SHORT).show(); finish(); }});
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT); klp.topMargin=Ui.dp(this,10); kick.setLayoutParams(klp);
        logCard.addView(kick);
        root.addView(logCard);

        setContentView(sv);
        bindService(new Intent(this, LinkCtrlService.class), conn, BIND_AUTO_CREATE);
    }

    private void openPcLink(EditText pcLink) {
        String u = pcLink.getText().toString().trim();
        if (u.isEmpty()) { Toast.makeText(this, "Paste the PC link from desktop app first", Toast.LENGTH_SHORT).show(); return; }
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://" + u;
        try {
            android.net.Uri uri = android.net.Uri.parse(u);
            android.net.Uri.Builder b = uri.buildUpon();
            String token = uri.getQueryParameter("token");
            b.clearQuery();
            if (token != null) b.appendQueryParameter("token", token);
            String finalUrl = b.build().toString();
            android.content.Intent i = new android.content.Intent(this, PcControlWebActivity.class);
            i.putExtra("url", finalUrl);
            startActivity(i);
        } catch (Exception e) { Toast.makeText(this, "Cannot open link: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private void startPhoneControl() {
        try {
            android.media.projection.MediaProjectionManager mpm =
                    (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            android.content.Intent captureIntent = null;
            if (Build.VERSION.SDK_INT >= 34) {
                // Force whole default display capture (avoids "App window only" chooser on Android 14+).
                // Called reflectively so this APK still builds against the Android 33 SDK.
                try {
                    Class<?> cfg = Class.forName("android.media.projection.MediaProjectionConfig");
                    Object defaultDisplay = cfg.getMethod("createConfigForDefaultDisplay").invoke(null);
                    captureIntent = (Intent) mpm.getClass()
                            .getMethod("createScreenCaptureIntent", cfg).invoke(mpm, defaultDisplay);
                } catch (Throwable ignored) {}
            }
            if (captureIntent == null) captureIntent = mpm.createScreenCaptureIntent();
            startActivityForResult(captureIntent, REQ_PROJECTION);
        } catch (Exception e) {
            Toast.makeText(this, "Cannot request screen capture: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PROJECTION) {
            if (res == RESULT_OK && data != null) {
                Intent i = new Intent(this, PhoneScreenServerService.class);
                i.putExtra("resultCode", res);
                i.putExtra("data", data);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                else startService(i);
                h.postDelayed(this::refreshPhoneControl, 800);
                Toast.makeText(this, "Phone control starting. Check the link above.", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Screen capture permission denied", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void refreshPhoneControl() {
        if (phoneStatus == null || phoneLinkView == null) return;
        if (PhoneScreenServerService.isRunning()) {
            String link = PhoneScreenServerService.getLink();
            phoneLinkView.setText(link);
            phoneStatus.setText("ACTIVE • " + link + "\nExpires in " + (PhoneScreenServerService.getRemainingMs() / 60000) + " min"
                    + (PhoneAccessibilityService.isEnabled(this) ? " • Touch control ON" : " • Enable Accessibility for mouse control")
                    + (LcKeyboardService.getInstance() != null ? " • PC keyboard ON" : " • Select LINKCTRL Keyboard to type from PC")
                    + (PhoneScreenServerService.getLastClientIp().isEmpty() ? "" : " • Last client: " + PhoneScreenServerService.getLastClientIp()));
            phoneStatus.setTextColor(Ui.GREEN);
        } else {
            phoneLinkView.setText("");
            phoneStatus.setText("Stopped. Start to share your phone screen with a PC on the same Wi-Fi."
                    + (PhoneScreenServerService.getLastError().isEmpty() ? "" : " (" + PhoneScreenServerService.getLastError() + ")"));
            phoneStatus.setTextColor(Ui.MUTED);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        refreshPhoneControl();
    }

    private void sendText() {
        String t = input.getText().toString().trim();
        if (t.isEmpty() || svc == null || !svc.isConnected()) return;
        svc.sendRemoteText(t); addLog("Sent remote text: " + t); input.setText("");
    }
    private void sendChat() {
        String t = input.getText().toString().trim();
        if (t.isEmpty() || svc == null || !svc.isConnected()) return;
        svc.sendChat(t); addLog("Chat: " + t); input.setText("");
    }
    private void refresh() {
        if (svc != null && svc.isConnected()) {
            DeviceInfo d = svc.getConnectedDevice();
            status.setText("Connected to " + (d!=null?d.name:"device") + " (" + (d!=null?d.ip:"") + ")");
        } else {
            status.setText("Not connected");
        }
        refreshPhoneControl();
    }
    private void addLog(String s) {
        logBuf.insert(0, s + "\n");
        if (logBuf.length() > 2000) logBuf.setLength(2000);
        logView.setText(logBuf.toString());
    }

    @Override protected void onDestroy() { super.onDestroy(); try { if (svc != null) svc.setListener(null); unbindService(conn);} catch(Exception ignored){} }
    @Override public void onStateChanged() { runOnUiThread(this::refresh); }
    @Override public void onLog(String msg) { runOnUiThread(() -> addLog(msg)); }
    @Override public void onPairRequest(DeviceInfo device, String code) {}
    @Override public void onPairResult(boolean ok, String msg) { runOnUiThread(() -> Toast.makeText(this,msg,Toast.LENGTH_SHORT).show()); }
    @Override public void onConnected(DeviceInfo device) { runOnUiThread(() -> { refresh(); addLog("Connected: " + device.name); }); }
    @Override public void onDisconnected(String reason) { runOnUiThread(() -> { refresh(); addLog("Disconnected: " + reason); Toast.makeText(this,"Disconnected: "+reason,Toast.LENGTH_LONG).show(); }); }
    @Override public void onMessage(String from, String text) { runOnUiThread(() -> addLog(from + ": " + text)); }
    @Override public void onFileMeta(String from, String name, long size) { runOnUiThread(() -> addLog("File offer: " + name + " ("+size+" bytes)")); }
}
