package com.cybernet.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;

import java.io.InputStream;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

public class MainActivity extends Activity {

    private EditText hostInput, portInput, userInput, passInput;
    private EditText targetInput, optionsInput, termInput;
    private TextView statusText, outputText, toolHint;
    private ScrollView outputScroll;
    private LinearLayout guiPanel, termPanel;
    private Button modeGuiBtn, modeTermBtn, connectBtn;

    private final ExecutorService exec = Executors.newCachedThreadPool();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicReference<Session> sessionRef = new AtomicReference<Session>(null);
    private volatile ChannelExec currentChannel = null;
    private volatile boolean running = false;

    private String selectedTool = "nmap";

    private static final String PREFS = "cybernet_prefs";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        hostInput = (EditText) findViewById(R.id.hostInput);
        portInput = (EditText) findViewById(R.id.portInput);
        userInput = (EditText) findViewById(R.id.userInput);
        passInput = (EditText) findViewById(R.id.passInput);
        targetInput = (EditText) findViewById(R.id.targetInput);
        optionsInput = (EditText) findViewById(R.id.optionsInput);
        termInput = (EditText) findViewById(R.id.termInput);
        statusText = (TextView) findViewById(R.id.statusText);
        outputText = (TextView) findViewById(R.id.outputText);
        toolHint = (TextView) findViewById(R.id.toolHint);
        outputScroll = (ScrollView) findViewById(R.id.outputScroll);
        guiPanel = (LinearLayout) findViewById(R.id.guiPanel);
        termPanel = (LinearLayout) findViewById(R.id.termPanel);
        modeGuiBtn = (Button) findViewById(R.id.modeGuiBtn);
        modeTermBtn = (Button) findViewById(R.id.modeTermBtn);
        connectBtn = (Button) findViewById(R.id.connectBtn);

        loadPrefs();
        wireUi();
        selectTool("nmap");
    }

    private void wireUi() {
        connectBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { connect(); }
        });
        findViewById(R.id.disconnectBtn).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { disconnect(); }
        });
        findViewById(R.id.runBtn).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runSelectedTool(); }
        });
        findViewById(R.id.stopBtn).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopCurrent(); }
        });
        findViewById(R.id.sendBtn).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendTerminal(); }
        });
        findViewById(R.id.clearBtn).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { outputText.setText(""); }
        });

        modeGuiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setMode(true); }
        });
        modeTermBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setMode(false); }
        });

        termInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                    sendTerminal();
                    return true;
                }
                return false;
            }
        });

        bindTool(R.id.toolNmap, "nmap");
        bindTool(R.id.toolWireshark, "wireshark");
        bindTool(R.id.toolAircrack, "aircrack");
        bindTool(R.id.toolIfconfig, "ifconfig");
        bindTool(R.id.toolNetstat, "netstat");
        bindTool(R.id.toolPing, "ping");
    }

    private void bindTool(int id, final String tool) {
        findViewById(id).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectTool(tool); }
        });
    }

    private void setMode(boolean gui) {
        guiPanel.setVisibility(gui ? View.VISIBLE : View.GONE);
        termPanel.setVisibility(gui ? View.GONE : View.VISIBLE);
        if (gui) {
            modeGuiBtn.setBackgroundResource(R.drawable.btn_accent);
            modeGuiBtn.setTextColor(0xFF0B0F14);
            modeTermBtn.setBackgroundResource(R.drawable.btn_panel);
            modeTermBtn.setTextColor(0xFFE6EDF3);
        } else {
            modeTermBtn.setBackgroundResource(R.drawable.btn_accent);
            modeTermBtn.setTextColor(0xFF0B0F14);
            modeGuiBtn.setBackgroundResource(R.drawable.btn_panel);
            modeGuiBtn.setTextColor(0xFFE6EDF3);
        }
    }

    private void selectTool(String tool) {
        selectedTool = tool;
        String hint;
        String defTarget = targetInput.getText().toString().trim();
        String defOpts = "";
        if ("nmap".equals(tool)) {
            hint = "Selected: nmap — network scanner/mapper (runs on remote).";
            defOpts = "-sV -T4";
        } else if ("wireshark".equals(tool)) {
            hint = "Selected: tshark (wireshark CLI) — packet capture/analyze on remote.";
            defOpts = "-i any -c 100";
            if (defTarget.length() == 0) defTarget = "";
        } else if ("aircrack".equals(tool)) {
            hint = "Selected: aircrack-ng suite — WiFi audit on remote (needs monitor-mode iface/root on remote).";
            defOpts = "--help";
        } else if ("ifconfig".equals(tool)) {
            hint = "Selected: ip/ifconfig — show network interfaces on remote.";
            defOpts = "addr";
        } else if ("netstat".equals(tool)) {
            hint = "Selected: ss/netstat — show connections on remote.";
            defOpts = "-tulpen";
        } else if ("ping".equals(tool)) {
            hint = "Selected: ping — connectivity test from remote.";
            defOpts = "-c 4";
        } else {
            hint = "Selected: " + tool;
        }
        toolHint.setText(hint);
        // Only prefill options when empty to avoid clobbering user input
        if (optionsInput.getText().toString().trim().length() == 0) {
            optionsInput.setText(defOpts);
        }
        // highlight selected tool button
        int[] ids = {R.id.toolNmap, R.id.toolWireshark, R.id.toolAircrack, R.id.toolIfconfig, R.id.toolNetstat, R.id.toolPing};
        String[] names = {"nmap","wireshark","aircrack","ifconfig","netstat","ping"};
        for (int i = 0; i < ids.length; i++) {
            Button b = (Button) findViewById(ids[i]);
            boolean sel = names[i].equals(tool);
            b.setBackgroundResource(sel ? R.drawable.btn_accent : R.drawable.btn_panel);
            b.setTextColor(sel ? 0xFF0B0F14 : 0xFFE6EDF3);
        }
    }

    private void connect() {
        final String host = hostInput.getText().toString().trim();
        final String user = userInput.getText().toString().trim();
        final String pass = passInput.getText().toString();
        final String portStr = portInput.getText().toString().trim();
        if (host.length() == 0 || user.length() == 0) {
            append("[!] Host and username are required.\n");
            return;
        }
        int port = 22;
        try { port = Integer.parseInt(portStr); } catch (Exception ignored) {}
        final int fport = port;
        savePrefs();
        append("[*] Connecting to " + user + "@" + host + ":" + fport + " ...\n");
        setStatusConnecting();
        exec.submit(new Runnable() {
            @Override public void run() {
                try {
                    disconnectSessionOnly();
                    JSch jsch = new JSch();
                    Session s = jsch.getSession(user, host, fport);
                    s.setPassword(pass);
                    Properties config = new Properties();
                    config.put("StrictHostKeyChecking", "no");
                    config.put("PreferredAuthentications", "password,keyboard-interactive,publickey");
                    s.setConfig(config);
                    s.setTimeout(15000);
                    s.connect(15000);
                    sessionRef.set(s);
                    append("[+] Connected.\n");
                    setStatusConnected();
                    // quick probe
                    runCommandInternal("echo '--- remote ---'; uname -a; echo '--- tools ---'; for t in nmap tshark wireshark aircrack-ng airmon-ng ip ifconfig ss netstat ping; do command -v $t >/dev/null 2>&1 && echo OK:$t; done; echo '--- end ---'", false);
                } catch (final Exception e) {
                    append("[!] Connect failed: " + e.getMessage() + "\n");
                    setStatusDisconnected();
                    sessionRef.set(null);
                }
            }
        });
    }

    private void disconnect() {
        stopCurrent();
        disconnectSessionOnly();
        append("[*] Disconnected.\n");
        setStatusDisconnected();
    }

    private void disconnectSessionOnly() {
        Session s = sessionRef.getAndSet(null);
        if (s != null) {
            try { s.disconnect(); } catch (Exception ignored) {}
        }
    }

    private boolean isConnected() {
        Session s = sessionRef.get();
        return s != null && s.isConnected();
    }

    private void runSelectedTool() {
        if (!isConnected()) { append("[!] Not connected. Connect to your remote machine first.\n"); return; }
        String target = targetInput.getText().toString().trim();
        String opts = optionsInput.getText().toString().trim();
        String cmd = buildCommand(selectedTool, target, opts);
        if (cmd == null) return;
        append("\n$ " + cmd + "\n");
        runCommandInternal(cmd, true);
    }

    private String buildCommand(String tool, String target, String opts) {
        // Basic sanitation: block newlines and obvious shell metacharacters in target/opts
        // but allow common flag chars. We still run via remote shell; this is a light guard.
        if (containsBad(target) || containsBad(opts)) {
            append("[!] Input contains disallowed characters.\n");
            return null;
        }
        if ("nmap".equals(tool)) {
            if (target.length() == 0) { append("[!] nmap needs a target (IP/host/CIDR).\n"); return null; }
            return "nmap " + opts + " " + shellQuote(target);
        } else if ("wireshark".equals(tool)) {
            // prefer tshark; fallback message
            String base = "command -v tshark >/dev/null 2>&1 && tshark " + opts;
            if (target.length() > 0) base = base + " -f " + shellQuote(target);
            base = base + " || echo '[!] tshark not found on remote. Install wireshark/tshark.'";
            return base;
        } else if ("aircrack".equals(tool)) {
            // if target looks like a file use aircrack-ng on it, else show suite help
            if (target.length() > 0) {
                return "aircrack-ng " + opts + " " + shellQuote(target);
            } else {
                return "echo 'aircrack-ng suite:'; aircrack-ng --help 2>&1 | head -40; echo; echo 'Tip: set target to a .cap file path on remote, or use Terminal mode for airmon-ng/airodump-ng.'";
            }
        } else if ("ifconfig".equals(tool)) {
            if (opts.length() == 0) opts = "addr";
            return "command -v ip >/dev/null 2>&1 && ip " + opts + " || ifconfig " + opts;
        } else if ("netstat".equals(tool)) {
            if (opts.length() == 0) opts = "-tulpen";
            return "command -v ss >/dev/null 2>&1 && ss " + opts + " || netstat " + opts;
        } else if ("ping".equals(tool)) {
            if (target.length() == 0) { append("[!] ping needs a target host/IP.\n"); return null; }
            if (opts.length() == 0) opts = "-c 4";
            return "ping " + opts + " " + shellQuote(target);
        }
        return tool + " " + opts + " " + shellQuote(target);
    }

    private boolean containsBad(String s) {
        if (s == null) return false;
        // disallow control chars and shell line breaks / backticks / $() that could surprise
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n' || c == '\r' || c == '`') return true;
        }
        return false;
    }

    private String shellQuote(String s) {
        if (s == null || s.length() == 0) return "";
        // single-quote safe wrap
        return "'" + s.replace("'", "'\"'\"'") + "'";
    }

    private void sendTerminal() {
        if (!isConnected()) { append("[!] Not connected.\n"); return; }
        String cmd = termInput.getText().toString().trim();
        if (cmd.length() == 0) return;
        termInput.setText("");
        append("\n$ " + cmd + "\n");
        runCommandInternal(cmd, true);
    }

    private void runCommandInternal(final String cmd, final boolean userInitiated) {
        final Session s = sessionRef.get();
        if (s == null || !s.isConnected()) {
            append("[!] No active SSH session.\n");
            setStatusDisconnected();
            return;
        }
        running = true;
        exec.submit(new Runnable() {
            @Override public void run() {
                ChannelExec ch = null;
                try {
                    ch = (ChannelExec) s.openChannel("exec");
                    currentChannel = ch;
                    ch.setCommand(cmd);
                    ch.setInputStream(null);
                    InputStream in = ch.getInputStream();
                    InputStream err = ch.getErrStream();
                    ch.connect(10000);

                    byte[] buf = new byte[4096];
                    while (true) {
                        boolean did = false;
                        while (in.available() > 0) {
                            int n = in.read(buf, 0, Math.min(buf.length, in.available()));
                            if (n < 0) break;
                            final String chunk = new String(buf, 0, n);
                            append(chunk);
                            did = true;
                        }
                        while (err.available() > 0) {
                            int n = err.read(buf, 0, Math.min(buf.length, err.available()));
                            if (n < 0) break;
                            final String chunk = new String(buf, 0, n);
                            append(chunk);
                            did = true;
                        }
                        if (ch.isClosed()) {
                            // drain remainder
                            while (in.available() > 0) {
                                int n = in.read(buf, 0, Math.min(buf.length, in.available()));
                                if (n < 0) break;
                                append(new String(buf, 0, n));
                            }
                            while (err.available() > 0) {
                                int n = err.read(buf, 0, Math.min(buf.length, err.available()));
                                if (n < 0) break;
                                append(new String(buf, 0, n));
                            }
                            break;
                        }
                        if (!did) {
                            try { Thread.sleep(120); } catch (InterruptedException ie) { break; }
                        }
                    }
                    final int exit = ch.getExitStatus();
                    append("\n[exit " + exit + "]\n");
                } catch (final Exception e) {
                    append("\n[!] Error: " + e.getMessage() + "\n");
                } finally {
                    if (ch != null) { try { ch.disconnect(); } catch (Exception ignored) {} }
                    if (currentChannel == ch) currentChannel = null;
                    running = false;
                }
            }
        });
    }

    private void stopCurrent() {
        ChannelExec ch = currentChannel;
        if (ch != null) {
            try { ch.disconnect(); } catch (Exception ignored) {}
            append("\n[*] Stopped.\n");
        } else if (running) {
            append("\n[*] Stop requested (no active channel).\n");
        } else {
            append("[*] Nothing running.\n");
        }
    }

    private void append(final String text) {
        main.post(new Runnable() {
            @Override public void run() {
                outputText.append(text);
                // keep buffer reasonable
                CharSequence cs = outputText.getText();
                if (cs.length() > 60000) {
                    outputText.setText(cs.subSequence(cs.length() - 40000, cs.length()));
                }
                outputScroll.post(new Runnable() {
                    @Override public void run() { outputScroll.fullScroll(View.FOCUS_DOWN); }
                });
            }
        });
    }

    private void setStatusConnected() {
        main.post(new Runnable() {
            @Override public void run() {
                statusText.setText("● Connected");
                statusText.setTextColor(0xFF00E5A8);
            }
        });
    }
    private void setStatusConnecting() {
        main.post(new Runnable() {
            @Override public void run() {
                statusText.setText("● Connecting...");
                statusText.setTextColor(0xFFFFD166);
            }
        });
    }
    private void setStatusDisconnected() {
        main.post(new Runnable() {
            @Override public void run() {
                statusText.setText("● Disconnected");
                statusText.setTextColor(0xFFFF6B6B);
            }
        });
    }

    private void savePrefs() {
        try {
            SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
            sp.edit()
                .putString("host", hostInput.getText().toString().trim())
                .putString("port", portInput.getText().toString().trim())
                .putString("user", userInput.getText().toString().trim())
                .apply();
        } catch (Exception ignored) {}
    }

    private void loadPrefs() {
        try {
            SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
            hostInput.setText(sp.getString("host", ""));
            portInput.setText(sp.getString("port", "22"));
            userInput.setText(sp.getString("user", ""));
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopCurrent();
        disconnectSessionOnly();
        exec.shutdownNow();
    }
}
