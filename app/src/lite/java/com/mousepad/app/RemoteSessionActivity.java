package com.mousepad.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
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
    private TextView status, logView;
    private EditText input;
    private View touchPad;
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
