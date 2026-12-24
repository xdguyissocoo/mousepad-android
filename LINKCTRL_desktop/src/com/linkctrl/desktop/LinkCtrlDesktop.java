package com.linkctrl.desktop;

import javax.swing.*;
import java.awt.datatransfer.StringSelection;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.awt.image.BufferedImage;


public class LinkCtrlDesktop {
    static final String MAGIC = "LINKCTRL1";
    static final int UDP_PORT = 17830;
    static final int TCP_PORT = 17831;

    // protocol
    static final String D_HELLO="HELLO";
    static final String M_PAIR_REQUEST="PAIR_REQUEST";
    static final String M_PAIR_ACCEPT="PAIR_ACCEPT";
    static final String M_PAIR_REJECT="PAIR_REJECT";
    static final String M_CONNECT_NOTICE="CONNECT_NOTICE";
    static final String M_DISCONNECT="DISCONNECT";
    static final String M_KICK="KICK";
    static final String M_PING="PING";
    static final String M_PONG="PONG";
    static final String M_CHAT="CHAT";
    static final String M_FILE_META="FILE_META";
    static final String M_REMOTE_TEXT="REMOTE_TEXT";
    static final String M_REMOTE_TAP="REMOTE_TAP";
    static final String M_REMOTE_BACK="REMOTE_BACK";
    static final String M_REMOTE_HOME="REMOTE_HOME";

    static String esc(String s){ if(s==null)return ""; return s.replace("\\","\\\\").replace("|","\\p").replace("\n","\\n"); }
    static String unesc(String s){ if(s==null)return ""; return s.replace("\\n","\n").replace("\\p","|").replace("\\\\","\\"); }

    static class Device {
        String id,name,ip,platform; int port; long lastSeen;
        Device(String id,String name,String ip,int port,String platform){this.id=id;this.name=name;this.ip=ip;this.port=port;this.platform=platform;this.lastSeen=System.currentTimeMillis();}
        public String toString(){ return name+"  ("+platform+" • "+ip+":"+port+")"; }
        String key(){return ip+":"+port;}
    }

    private final JFrame frame = new JFrame("LINKCTRL - Desktop (Local Mode)");
    private final DefaultListModel<Device> deviceModel = new DefaultListModel<>();
    private final JList<Device> deviceList = new JList<>(deviceModel);
    private final JTextArea log = new JTextArea();
    private final JLabel status = new JLabel("Status: Ready (not connected)");
    private final JLabel ipLabel = new JLabel();
    private final JCheckBox localOnly = new JCheckBox("Local mode only (same network)", true);
    private final JCheckBox requireApproval = new JCheckBox("Require approval for incoming connections", true);
    private final JCheckBox notifications = new JCheckBox("Connection notifications", true);
    private final JTextField nameField = new JTextField(System.getProperty("user.name", "PC"));
    private final JTextField msgField = new JTextField();
    private final JTextField phoneLinkField = new JTextField();
    private PhoneControlPanel phonePanel;
    private final JButton kickBtn = new JButton("Kick Stranger / Disconnect");
    private final JButton connectBtn = new JButton("Connect to Selected");
    private final JButton sendBtn = new JButton("Send Chat");
    private final JButton sendTextBtn = new JButton("Send Remote Text");

    private final Map<String,Device> discovered = new LinkedHashMap<>();
    private final ExecutorService exec = Executors.newCachedThreadPool();
    private volatile boolean running = true;
    private DatagramSocket udpSocket;
    private ServerSocket serverSocket;
    private Socket activeSocket;
    private BufferedWriter activeOut;
    private Device connected;
    private String deviceId = UUID.randomUUID().toString().substring(0,8);
    private String pendingCode = null;
    private Device pendingDevice = null;
    private final Object pairLock = new Object();

    // Screen share (for phone browser control)
    private ScreenServer screenServer;
    private final int screenPort = 17832;
    private final String screenToken = java.util.UUID.randomUUID().toString().replace("-","").substring(0, 12);
    private final JLabel screenShareLabel = new JLabel();

    public static void main(String[] args) throws Exception {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) {}
        SwingUtilities.invokeLater(() -> new LinkCtrlDesktop().start());
    }

    void start() {
        buildUI();
        frame.setVisible(true);
        exec.execute(this::udpListenLoop);
        exec.execute(this::tcpListenLoop);
        exec.execute(this::broadcastLoop);
        exec.execute(this::cleanupLoop);
        log("LINKCTRL Desktop started. Device ID: " + deviceId);
        log("Local mode ON: only same-network devices should be used.");
    }

    void buildUI() {
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter(){ public void windowClosing(WindowEvent e){ shutdown(); }});
        frame.setSize(980, 760);
        frame.setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout(10,10));
        root.setBorder(new EmptyBorder(12,12,12,12));
        root.setBackground(new Color(10,10,10));

        JPanel top = new JPanel(new BorderLayout(8,8));
        top.setOpaque(false);
        JLabel title = new JLabel("LINKCTRL Desktop");
        title.setForeground(new Color(0xF0F0F5)); title.setFont(title.getFont().deriveFont(Font.BOLD, 26f));
        JLabel sub = new JLabel("Local-mode remote control companion (Windows / Linux / macOS)");
        sub.setForeground(new Color(0x9A9AA5));
        JPanel tleft = new JPanel(new GridLayout(0,1)); tleft.setOpaque(false); tleft.add(title); tleft.add(sub);
        top.add(tleft, BorderLayout.WEST);
        status.setForeground(new Color(0x00D1FF));
        ipLabel.setForeground(new Color(0x9A9AA5));
        screenShareLabel.setForeground(new Color(0x4CAF82));
        JPanel tright = new JPanel(new GridLayout(0,1)); tright.setOpaque(false); tright.add(status); tright.add(ipLabel); tright.add(screenShareLabel);
        top.add(tright, BorderLayout.EAST);
        root.add(top, BorderLayout.NORTH);

        JPanel center = new JPanel(new GridLayout(1,2,10,10)); center.setOpaque(false);

        JPanel left = new JPanel(new BorderLayout(8,8));
        left.setBackground(new Color(20,20,24));
        left.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(42,42,51)), new EmptyBorder(10,10,10,10)));
        JLabel dl = new JLabel("Devices on Same Network"); dl.setForeground(new Color(0xF0F0F5)); dl.setFont(dl.getFont().deriveFont(Font.BOLD));
        left.add(dl, BorderLayout.NORTH);
        deviceList.setBackground(new Color(28,28,34)); deviceList.setForeground(new Color(0xF0F0F5)); deviceList.setSelectionBackground(new Color(0x6A0DAD));
        left.add(new JScrollPane(deviceList), BorderLayout.CENTER);
        JPanel leftBtns = new JPanel(new GridLayout(0,1,6,6)); leftBtns.setOpaque(false);
        stylePrimary(connectBtn); styleDanger(kickBtn);
        connectBtn.addActionListener(e -> connectSelected());
        kickBtn.addActionListener(e -> kick());
        leftBtns.add(connectBtn); leftBtns.add(kickBtn);
        left.add(leftBtns, BorderLayout.SOUTH);

        JPanel right = new JPanel(new BorderLayout(8,8));
        right.setBackground(new Color(20,20,24));
        right.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(42,42,51)), new EmptyBorder(10,10,10,10)));
        JLabel ll = new JLabel("Session / Events (notifications)"); ll.setForeground(new Color(0xF0F0F5)); ll.setFont(ll.getFont().deriveFont(Font.BOLD));
        right.add(ll, BorderLayout.NORTH);
        log.setEditable(false); log.setBackground(new Color(12,12,14)); log.setForeground(new Color(0xD8D8E0)); log.setLineWrap(true); log.setWrapStyleWord(true);
        right.add(new JScrollPane(log), BorderLayout.CENTER);

        JPanel msgPanel = new JPanel(new BorderLayout(6,6)); msgPanel.setOpaque(false);
        msgField.setBackground(new Color(28,28,34)); msgField.setForeground(Color.WHITE); msgField.setCaretColor(Color.WHITE);
        msgPanel.add(msgField, BorderLayout.CENTER);
        JPanel msgBtns = new JPanel(new GridLayout(1,0,6,6)); msgBtns.setOpaque(false);
        stylePrimary(sendBtn); styleGhost(sendTextBtn);
        sendBtn.addActionListener(e -> sendChat());
        sendTextBtn.addActionListener(e -> sendRemoteText());
        msgBtns.add(sendBtn); msgBtns.add(sendTextBtn);
        msgPanel.add(msgBtns, BorderLayout.EAST);
        right.add(msgPanel, BorderLayout.SOUTH);

        center.add(left); center.add(right);
        root.add(center, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(8,8)); bottom.setOpaque(false);
        JPanel opts = new JPanel(new GridLayout(1,0,8,8)); opts.setOpaque(false);
        styleCheck(localOnly); styleCheck(requireApproval); styleCheck(notifications);
        nameField.setBackground(new Color(28,28,34)); nameField.setForeground(Color.WHITE); nameField.setCaretColor(Color.WHITE);
        JPanel nameP = new JPanel(new BorderLayout(4,4)); nameP.setOpaque(false);
        JLabel nl = new JLabel("Device name:"); nl.setForeground(new Color(0x9A9AA5)); nameP.add(nl, BorderLayout.WEST); nameP.add(nameField, BorderLayout.CENTER);
        JButton copyLink = new JButton("Copy Phone Control Link");
        styleGhost(copyLink);
        copyLink.addActionListener(e -> copyScreenLink());
        JPanel nameRow = new JPanel(new BorderLayout(6,6)); nameRow.setOpaque(false);
        nameRow.add(nameP, BorderLayout.CENTER); nameRow.add(copyLink, BorderLayout.EAST);
        opts.add(localOnly); opts.add(requireApproval); opts.add(notifications); opts.add(nameRow);
        bottom.add(opts, BorderLayout.NORTH);

        JPanel phoneRow = new JPanel(new BorderLayout(6,6)); phoneRow.setOpaque(false);
        JLabel pl = new JLabel("Android phone link:"); pl.setForeground(new Color(0x9A9AA5));
        phoneLinkField.setBackground(new Color(28,28,34)); phoneLinkField.setForeground(Color.WHITE); phoneLinkField.setCaretColor(Color.WHITE);
        phoneLinkField.setToolTipText("Paste the link shown in LINKCTRL Android → Remote Session → Start Phone Screen Sharing");
        JButton openPhone = new JButton("Control Android Phone");
        stylePrimary(openPhone);
        openPhone.addActionListener(e -> openPhoneControl());
        phoneRow.add(pl, BorderLayout.WEST);
        phoneRow.add(phoneLinkField, BorderLayout.CENTER);
        phoneRow.add(openPhone, BorderLayout.EAST);
        bottom.add(phoneRow, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);

        frame.setContentPane(root);
        refreshIp();
        startScreenServer();
    }

    void stylePrimary(JButton b){ b.setBackground(new Color(0x6A0DAD)); b.setForeground(Color.WHITE); b.setFocusPainted(false); }
    void styleDanger(JButton b){ b.setBackground(new Color(0x8B1E1E)); b.setForeground(Color.WHITE); b.setFocusPainted(false); }
    void styleGhost(JButton b){ b.setBackground(new Color(0x1C1C22)); b.setForeground(new Color(0xF0F0F5)); b.setFocusPainted(false); }
    void styleCheck(JCheckBox c){ c.setOpaque(false); c.setForeground(new Color(0xD8D8E0)); }

    void refreshIp() { 
        ipLabel.setText("This PC: " + getLocalIp() + "  •  Port: " + TCP_PORT + "  •  ID: " + deviceId); 
        String url = "http://" + getLocalIp() + ":" + screenPort + "/?token=" + screenToken;
        screenShareLabel.setText("Phone screen link (paste in Android app): " + url);
    }

    void startScreenServer() {
        try {
            screenServer = new ScreenServer(screenPort, screenToken);
            screenServer.start();
            log("Screen share server started: http://" + getLocalIp() + ":" + screenPort + " (token " + screenToken + ")");
            log("On your phone (same Wi-Fi), open that link to view/control this PC.");
        } catch (Throwable t) {
            log("Screen share server failed to start: " + t);
            screenShareLabel.setText("Screen share unavailable: " + t.getMessage());
        }
    }

    void copyScreenLink() {
        String text = "http://" + getLocalIp() + ":" + screenPort + "/?token=" + screenToken;
        try {
            java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection(text);
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
            JOptionPane.showMessageDialog(frame, "Copied:\n" + text + "\n\nOpen this on your phone (same Wi-Fi). It will show only the PC screen.");
        } catch (Exception e) {
            alert("Could not copy link: " + e.getMessage());
        }
    }

    void openPhoneControl() {
        String raw = phoneLinkField.getText().trim();
        if (raw.isEmpty()) {
            alert("On your Android phone: open LINKCTRL → Remote Session → 'Start Phone Screen Sharing', then paste the link shown (or tap Copy Phone Link).\n\nThen click 'Control Android Phone' here.");
            return;
        }
        try {
            if (!raw.startsWith("http://") && !raw.startsWith("https://")) raw = "http://" + raw;
            URI u = new URI(raw);
            String host = u.getHost();
            if (host == null || (localOnly.isSelected() && !isPrivateLanIp(host) && !"127.0.0.1".equals(host))) {
                alert("Local mode only: enter your phone's local Wi-Fi IP (e.g. http://192.168.1.25:17833/?token=...).");
                return;
            }
            String token = null;
            for (String part : (u.getRawQuery() == null ? "" : u.getRawQuery()).split("&")) {
                int i = part.indexOf('=');
                if (i > 0 && "token".equals(URLDecoder.decode(part.substring(0, i), "UTF-8"))) {
                    token = URLDecoder.decode(part.substring(i + 1), "UTF-8");
                }
            }
            if (token == null || token.isEmpty()) { alert("Missing token in phone link. Copy the full link from the Android app."); return; }
            if (phonePanel != null) phonePanel.close();
            phonePanel = new PhoneControlPanel(raw, token, frame);
            log("Started phone screen control: " + host + " (same Wi-Fi, token required)");
            notifyUser("Phone control started", "Viewing/controlling Android phone at " + host);
        } catch (Exception e) {
            alert("Could not open phone control: " + e.getMessage());
            log("Phone control error: " + e.getMessage());
        }
    }

    // Networking
    void broadcastLoop() {
        while (running) {
            try { sendBroadcastHello(); } catch (Exception ignored) {}
            sleep(3000);
        }
    }

    void sendBroadcastHello() throws Exception {
        DatagramSocket ds = null;
        try {
            ds = new DatagramSocket();
            ds.setBroadcast(true);
            String msg = MAGIC+"|"+D_HELLO+"|"+esc(nameField.getText().trim().isEmpty()?"PC":nameField.getText().trim())+"|"+TCP_PORT+"|"+deviceId+"|"+osName();
            byte[] data = msg.getBytes("UTF-8");
            DatagramPacket p = new DatagramPacket(data, data.length, InetAddress.getByName("255.255.255.255"), UDP_PORT);
            ds.send(p);
        } finally { if (ds!=null) ds.close(); }
    }

    void udpListenLoop() {
        try {
            udpSocket = new DatagramSocket(null);
            udpSocket.setReuseAddress(true);
            udpSocket.bind(new InetSocketAddress("0.0.0.0", UDP_PORT));
            udpSocket.setBroadcast(true);
            byte[] buf = new byte[2048];
            while (running) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                udpSocket.receive(p);
                handleUdp(new String(p.getData(),0,p.getLength(),"UTF-8"), p.getAddress().getHostAddress());
            }
        } catch (Exception e) { if (running) log("UDP listener error: " + e.getMessage()); }
    }

    void handleUdp(String msg, String fromIp) {
        try {
            if (msg==null || !msg.startsWith(MAGIC+"|")) return;
            String[] parts = msg.split("\\|",-1);
            if (parts.length < 3) return;
            if (!D_HELLO.equals(parts[1])) return;
            String name = unesc(parts.length>2?parts[2]:"Unknown");
            int port = parts.length>3?Integer.parseInt(parts[3]):TCP_PORT;
            String id = parts.length>4?parts[4]:fromIp;
            String platform = parts.length>5?parts[5]:"Unknown";
            if (id.equals(deviceId)) return;
            if (localOnly.isSelected() && !isPrivateLanIp(fromIp)) return;
            Device d = new Device(id,name,fromIp,port,platform); d.lastSeen = System.currentTimeMillis();
            synchronized (discovered) { discovered.put(d.key(), d); }
            SwingUtilities.invokeLater(this::refreshDevices);
        } catch (Exception ignored) {}
    }

    void cleanupLoop() {
        while (running) {
            long now = System.currentTimeMillis();
            synchronized (discovered) {
                discovered.values().removeIf(d -> now - d.lastSeen > 12000);
            }
            SwingUtilities.invokeLater(this::refreshDevices);
            sleep(3000);
        }
    }

    void refreshDevices() {
        Device sel = deviceList.getSelectedValue();
        String selKey = sel!=null?sel.key():null;
        deviceModel.clear();
        synchronized (discovered) { for (Device d : discovered.values()) deviceModel.addElement(d); }
        if (selKey != null) {
            for (int i=0;i<deviceModel.size();i++) if (deviceModel.get(i).key().equals(selKey)) { deviceList.setSelectedIndex(i); break; }
        }
        refreshIp();
        status.setText(connected != null ? "Status: CONNECTED to " + connected.name + " ("+connected.ip+")" : "Status: Ready (not connected)");
    }

    void tcpListenLoop() {
        try {
            serverSocket = new ServerSocket(TCP_PORT);
            log("Listening on TCP port " + TCP_PORT);
            while (running) {
                Socket s = serverSocket.accept();
                String rip = s.getInetAddress()!=null?s.getInetAddress().getHostAddress():"";
                if (localOnly.isSelected() && !isPrivateLanIp(rip)) {
                    try { s.close(); } catch (Exception ignored) {}
                    log("Blocked non-local connection from " + rip);
                    continue;
                }
                if (connected != null) {
                    try { BufferedWriter w = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),"UTF-8")); w.write(M_PAIR_REJECT+"|Busy\n"); w.flush(); s.close(); } catch (Exception ignored) {}
                    continue;
                }
                exec.execute(() -> handleIncoming(s));
            }
        } catch (Exception e) { if (running) log("TCP listener error: " + e.getMessage()); }
    }

    void handleIncoming(Socket s) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(),"UTF-8"));
            BufferedWriter w = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),"UTF-8"));
            String line = r.readLine();
            if (line == null) { s.close(); return; }
            String[] p = line.split("\\|",-1);
            if (!M_PAIR_REQUEST.equals(p[0])) { s.close(); return; }
            String rid = p.length>1?unesc(p[1]):"unknown";
            String rname = p.length>2?unesc(p[2]):"Unknown";
            String platform = p.length>3?unesc(p[3]):"Unknown";
            String code = p.length>4?p[4]:"";
            String ip = s.getInetAddress()!=null?s.getInetAddress().getHostAddress():"";
            Device dev = new Device(rid,rname,ip,TCP_PORT,platform);
            boolean approved = true;
            if (requireApproval.isSelected()) {
                approved = confirm("Incoming pair request", "Device: "+rname+" ("+ip+")\nPlatform: "+platform+"\nCode: "+code+"\n\nAllow this device to connect?");
            }
            if (!approved) {
                w.write(M_PAIR_REJECT+"|Rejected\n"); w.flush(); s.close(); log("Rejected pair request from " + rname); return;
            }
            w.write(M_PAIR_ACCEPT+"|"+esc(deviceId)+"|"+esc(nameField.getText().trim())+"\n"); w.flush();
            attachSocket(s,r,w,dev);
        } catch (Exception e) { try { s.close(); } catch (Exception ignored) {} }
    }

    void connectSelected() {
        Device d = deviceList.getSelectedValue();
        if (d == null) { JOptionPane.showMessageDialog(frame, "Select a device first."); return; }
        exec.execute(() -> {
            try {
                if (localOnly.isSelected() && !isSameLan(getLocalIp(), d.ip)) {
                    alert("Local mode only: selected device is not on the same network.");
                    return;
                }
                Socket s = new Socket();
                s.connect(new InetSocketAddress(d.ip, d.port), 5000);
                BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(),"UTF-8"));
                BufferedWriter w = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),"UTF-8"));
                String code = String.valueOf(100000 + new Random().nextInt(900000));
                w.write(M_PAIR_REQUEST+"|"+esc(deviceId)+"|"+esc(nameField.getText().trim())+"|"+esc(osName())+"|"+code+"\n"); w.flush();
                log("Pair request sent to " + d.name + " code " + code);
                String resp = r.readLine();
                if (resp == null) { s.close(); alert("No response from device."); return; }
                String[] p = resp.split("\\|",-1);
                if (M_PAIR_ACCEPT.equals(p[0])) {
                    d.id = p.length>1?unesc(p[1]):d.id;
                    d.name = p.length>2?unesc(p[2]):d.name;
                    attachSocket(s,r,w,d);
                } else {
                    String reason = p.length>1?unesc(p[1]):"Rejected";
                    s.close(); alert("Pair rejected: " + reason); log("Pair rejected: " + reason);
                }
            } catch (Exception e) { alert("Connect failed: " + e.getMessage()); log("Connect failed: " + e.getMessage()); }
        });
    }

    void attachSocket(Socket s, BufferedReader r, BufferedWriter w, Device dev) {
        synchronized (this) {
            activeSocket = s; activeOut = w; connected = dev;
        }
        log("CONNECTED to " + dev.name + " (" + dev.ip + ")");
        notifyUser("Device connected", dev.name + " connected.");
        sendRaw(M_CONNECT_NOTICE+"|"+esc(deviceId)+"|"+esc(nameField.getText().trim()));
        SwingUtilities.invokeLater(this::refreshDevices);
        try {
            String line;
            while (running && (line = r.readLine()) != null) handleLine(line);
        } catch (Exception ignored) {}
        finally {
            String name = dev.name;
            disconnectInternal("Connection closed");
            log("DISCONNECTED: " + name);
            notifyUser("Device disconnected", name + " disconnected.");
            SwingUtilities.invokeLater(this::refreshDevices);
        }
    }

    void handleLine(String line) {
        String[] p = line.split("\\|",-1);
        String type = p[0];
        switch (type) {
            case M_DISCONNECT:
            case M_KICK:
                String reason = p.length>1?unesc(p[1]):"Disconnected";
                log("Remote ended session: " + reason);
                notifyUser("Session ended", reason);
                disconnectInternal(reason);
                break;
            case M_PING: sendRaw(M_PONG); break;
            case M_CHAT:
                String txt = p.length>1?unesc(p[1]):"";
                log("Chat from " + (connected!=null?connected.name:"peer") + ": " + txt);
                notifyUser("Message", (connected!=null?connected.name:"Peer") + ": " + txt);
                break;
            case M_CONNECT_NOTICE:
                log("Peer confirmed connection: " + (p.length>2?unesc(p[2]):"device"));
                notifyUser("Device connected", (p.length>2?unesc(p[2]):"A device") + " is connected.");
                break;
            case M_FILE_META:
                log("File offer from peer: " + (p.length>1?unesc(p[1]):"file") + " ("+(p.length>2?p[2]:"0")+" bytes)");
                notifyUser("File offer", "Incoming file: " + (p.length>1?unesc(p[1]):"file"));
                break;
            case M_REMOTE_TEXT:
                log("Remote text received: " + (p.length>1?unesc(p[1]):""));
                break;
            case M_REMOTE_TAP:
                log("Remote tap: " + (p.length>1?p[1]:"?") + "," + (p.length>2?p[2]:"?"));
                break;
            case M_REMOTE_BACK: log("Remote command: BACK"); break;
            case M_REMOTE_HOME: log("Remote command: HOME"); break;
            default:
                log("Received: " + line);
        }
    }

    void sendChat() {
        String t = msgField.getText().trim(); if (t.isEmpty()) return;
        if (connected == null) { alert("Not connected."); return; }
        sendRaw(M_CHAT+"|"+esc(t)); log("You (chat): " + t); msgField.setText("");
        // Auto-scroll and offer copy
        SwingUtilities.invokeLater(() -> {
            log.setCaretPosition(log.getDocument().getLength());
            // Append a copy hint line that will auto-remove
            SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss");
            String stamp = sdf.format(new Date());
            log.append("\n[" + stamp + "] Type 'copy <number>' to copy this message, or select text manually.");
        });
    }
    void sendRemoteText() {
        String t = msgField.getText().trim(); if (t.isEmpty()) return;
        if (connected == null) { alert("Not connected."); return; }
        sendRaw(M_REMOTE_TEXT+"|"+esc(t)); log("You (remote text): " + t); msgField.setText("");
    }

    synchronized void sendRaw(String msg) {
        try { if (activeOut != null) { activeOut.write(msg); activeOut.write("\n"); activeOut.flush(); } } catch (Exception e) { log("Send failed: "+e.getMessage()); }
    }

    void kick() {
        if (connected == null) { alert("No active session."); return; }
        int ok = JOptionPane.showConfirmDialog(frame, "Kick/disconnect the connected device?", "Kick Stranger", JOptionPane.YES_NO_OPTION);
        if (ok != JOptionPane.YES_OPTION) return;
        sendRaw(M_KICK+"|"+esc("Kicked by owner"));
        log("Kicked device: " + connected.name);
        notifyUser("Device kicked", "You kicked " + connected.name);
        disconnectInternal("Kicked by owner");
        refreshDevices();
    }

    void disconnectInternal(String reason) {
        synchronized (this) {
            try { if (activeSocket != null) activeSocket.close(); } catch (Exception ignored) {}
            activeSocket = null; activeOut = null; connected = null;
        }
    }

    void shutdown() {
        running = false;
        try { sendRaw(M_DISCONNECT+"|"+esc("Desktop app closed")); } catch (Exception ignored) {}
        disconnectInternal("App closed");
        try { if (screenServer!=null) screenServer.stop(); } catch (Exception ignored) {}
        try { if (phonePanel!=null) phonePanel.close(); } catch (Exception ignored) {}
        try { if (udpSocket!=null) udpSocket.close(); } catch (Exception ignored) {}
        try { if (serverSocket!=null) serverSocket.close(); } catch (Exception ignored) {}
        frame.dispose();
        System.exit(0);
    }

    // Utils
    void log(String s) {
        String line = new SimpleDateFormat("HH:mm:ss").format(new Date()) + "  " + s;
        System.out.println(line);
        SwingUtilities.invokeLater(() -> {
            log.append(line + "\n");
            log.setCaretPosition(log.getDocument().getLength());
        });
    }
    void alert(String m) { SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(frame, m)); }

    // Right-click context menu for log
    private final JPopupMenu logPopup = new JPopupMenu();
    private JMenuItem logCopyItem;
    {
        logCopyItem = new JMenuItem("Copy");
        logCopyItem.addActionListener(e -> {
            String selection = log.getSelectedText();
            if (selection != null) {
                StringSelection ss = new StringSelection(selection);
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(ss, null);
                alert("Copied to clipboard");
            }
        });
        logPopup.add(logCopyItem);
        log.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) logPopup.show(log, e.getX(), e.getY());
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) logPopup.show(log, e.getX(), e.getY());
            }
        });
    }
    boolean confirm(String title, String msg) {
        final boolean[] res = new boolean[1];
        try { SwingUtilities.invokeAndWait(() -> res[0] = JOptionPane.showConfirmDialog(frame, msg, title, JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION); }
        catch (Exception e) { res[0] = false; }
        return res[0];
    }
    void notifyUser(String title, String msg) {
        if (!notifications.isSelected()) return;
        log("[NOTIFY] " + title + ": " + msg);
        // desktop notification best-effort
        try {
            if (SystemTray.isSupported()) {
                SystemTray tray = SystemTray.getSystemTray();
                Image img = new java.awt.image.BufferedImage(16,16,java.awt.image.BufferedImage.TYPE_INT_ARGB);
                TrayIcon icon = new TrayIcon(img, "LINKCTRL");
                icon.setImageAutoSize(true);
                tray.add(icon);
                icon.displayMessage(title, msg, TrayIcon.MessageType.INFO);
                new javax.swing.Timer(3000, e -> tray.remove(icon)).start();
            }
        } catch (Exception ignored) {}
        Toolkit.getDefaultToolkit().beep();
    }

    static String getLocalIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) {}
        return "127.0.0.1";
    }
    static boolean isPrivateLanIp(String ip) {
        if (ip == null) return false;
        return ip.startsWith("10.") || ip.startsWith("192.168.") || ip.startsWith("172.16.") || ip.startsWith("172.17.") || ip.startsWith("172.18.") || ip.startsWith("172.19.") || ip.startsWith("172.2") || ip.startsWith("172.30.") || ip.startsWith("172.31.");
    }
    static boolean isSameLan(String a, String b) {
        if (a==null||b==null) return false;
        int i=a.lastIndexOf('.'), j=b.lastIndexOf('.');
        return i>0 && j>0 && a.substring(0,i).equals(b.substring(0,j));
    }
    static String osName() {
        String os = System.getProperty("os.name","Unknown");
        if (os.toLowerCase().contains("win")) return "Windows";
        if (os.toLowerCase().contains("mac")) return "macOS";
        if (os.toLowerCase().contains("linux")) return "Linux";
        return os;
    }
    static void sleep(long ms){ try { Thread.sleep(ms); } catch (InterruptedException ignored) {} }
}
