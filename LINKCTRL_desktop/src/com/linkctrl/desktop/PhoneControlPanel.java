package com.linkctrl.desktop;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * PC-side live phone screen viewer + interactive mouse/keyboard controller.
 * Connects to the local HTTP server running in LINKCTRL Android (Full build).
 */
public class PhoneControlPanel {
    private final String base;
    private final String token;
    private final JFrame frame = new JFrame("LINKCTRL - Phone Screen Control");
    private final ScreenPanel screenPanel = new ScreenPanel();
    private final JLabel status = new JLabel("Connecting...");
    private final JTextField textField = new JTextField();
    private final JToolBar bar = new JToolBar();
    private final JPanel south = new JPanel(new BorderLayout(6, 6));
    private final ExecutorService exec = Executors.newCachedThreadPool();
    // Strict ordering for touch/key events (down -> move -> up)
    private final ExecutorService inputExec = Executors.newSingleThreadExecutor();
    private volatile boolean running = true;
    private volatile BufferedImage current;
    private volatile long lastMove = 0, lastHover = 0;
    private volatile double curX = 0.5, curY = 0.5;
    private boolean screenOnly = false;

    public PhoneControlPanel(String url, String token, JFrame parent) throws Exception {
        URI u = new URI(url);
        String host = u.getHost();
        if (host == null || (!LinkCtrlDesktop.isPrivateLanIp(host) && !"127.0.0.1".equals(host))) {
            throw new IllegalArgumentException("Local network address only (same Wi-Fi/LAN).");
        }
        int port = u.getPort() > 0 ? u.getPort() : 17833;
        this.base = "http://" + host + ":" + port;
        this.token = token;

        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.setSize(460, 880);
        if (parent != null) frame.setLocationRelativeTo(parent);
        frame.getContentPane().setBackground(Color.BLACK);

        screenPanel.setBackground(Color.BLACK);
        screenPanel.setFocusable(true);

        makeBar();
        frame.add(bar, BorderLayout.NORTH);
        frame.add(screenPanel, BorderLayout.CENTER);
        makeSouth();
        frame.add(south, BorderLayout.SOUTH);

        installMouse();
        installKeyboard();
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { close(); }
        });
        frame.setVisible(true);
        screenPanel.requestFocusInWindow();
        exec.execute(this::pollLoop);
    }

    /** Paints the phone frame with exact letterbox math; mouse normalization uses the same values. */
    private class ScreenPanel extends JPanel {
        private int drawW, drawH, offX, offY;

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            BufferedImage img = current;
            int w = getWidth(), h = getHeight();
            if (img == null || w < 10 || h < 10) return;
            double scale = Math.min(w / (double) img.getWidth(), h / (double) img.getHeight());
            drawW = Math.max(1, (int) Math.round(img.getWidth() * scale));
            drawH = Math.max(1, (int) Math.round(img.getHeight() * scale));
            offX = (w - drawW) / 2;
            offY = (h - drawH) / 2;
            g.drawImage(img, offX, offY, drawW, drawH, null);
        }

        double[] norm(MouseEvent e) {
            BufferedImage img = current;
            if (img == null || drawW <= 0 || drawH <= 0) return null;
            double x = (e.getX() - offX) / (double) drawW;
            double y = (e.getY() - offY) / (double) drawH;
            if (x < 0 || y < 0 || x > 1 || y > 1) return null;
            return new double[]{x, y};
        }
    }

    private void style(AbstractButton b, Color bg) {
        b.setBackground(bg);
        b.setForeground(Color.WHITE);
        b.setFocusPainted(false);
        b.setOpaque(true);
        b.setBorderPainted(false);
    }

    private void makeBar() {
        bar.setBackground(new Color(20, 20, 24));
        bar.setFloatable(false);
        Object[] keys = {
                "Back", "back", "Home", "home", "Recents", "recents",
                "Notifications", "notifications", "Quick", "quick_settings"
        };
        for (int i = 0; i < keys.length; i += 2) {
            final String action = (String) keys[i + 1];
            JButton b = new JButton((String) keys[i]);
            style(b, new Color(0x1C1C22));
            b.addActionListener(e -> { postControl("type=key&key=" + action); screenPanel.requestFocusInWindow(); });
            bar.add(b);
        }
        JButton full = new JButton("Screen Only");
        style(full, new Color(0x008FB3));
        full.addActionListener(e -> setScreenOnly(true));
        bar.add(full);
        JButton close = new JButton("Close");
        style(close, new Color(0x8B1E1E));
        close.addActionListener(e -> close());
        bar.add(close);
    }

    private void makeSouth() {
        south.setBackground(new Color(20, 20, 24));
        south.setBorder(new EmptyBorder(6, 8, 6, 8));
        status.setForeground(new Color(0x9A9AA5));
        south.add(status, BorderLayout.NORTH);

        JPanel kb = new JPanel(new BorderLayout(6, 6));
        kb.setOpaque(false);
        textField.setBackground(new Color(28, 28, 34));
        textField.setForeground(Color.WHITE);
        textField.setCaretColor(Color.WHITE);
        textField.setToolTipText("Type text and press Enter to send to the focused phone app (enable LINKCTRL Keyboard on phone)");
        textField.addActionListener(e -> sendText());
        kb.add(textField, BorderLayout.CENTER);

        JPanel quick = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        quick.setOpaque(false);
        addKey(quick, "Enter", 66);
        addKey(quick, "Del", 67);
        addKey(quick, "Tab", 61);
        addKey(quick, "Space", 62);
        addKey(quick, "\u2190", 21);
        addKey(quick, "\u2192", 22);
        addKey(quick, "\u2191", 19);
        addKey(quick, "\u2193", 20);
        kb.add(quick, BorderLayout.EAST);
        south.add(kb, BorderLayout.SOUTH);
    }

    private void addKey(JPanel p, String label, final int code) {
        JButton b = new JButton(label);
        style(b, new Color(0x6A0DAD));
        b.addActionListener(e -> { postControl("type=keycode&code=" + code); screenPanel.requestFocusInWindow(); });
        p.add(b);
    }

    private void setScreenOnly(boolean on) {
        screenOnly = on;
        bar.setVisible(!on);
        south.setVisible(!on);
        if (on) {
            frame.dispose();
            frame.setUndecorated(true);
            frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
        } else {
            frame.dispose();
            frame.setUndecorated(false);
            frame.setExtendedState(JFrame.NORMAL);
            frame.setSize(460, 880);
        }
        frame.setVisible(true);
        screenPanel.requestFocusInWindow();
    }

    private void installMouse() {
        MouseAdapter ma = new MouseAdapter() {
            private boolean down = false;

            private String coords(double[] p) {
                return String.format(java.util.Locale.US, "x=%.5f&y=%.5f&t=%d", curX, curY, System.currentTimeMillis());
            }

            @Override public void mouseMoved(MouseEvent e) {
                double[] p = screenPanel.norm(e);
                if (p == null || down) return;
                curX = p[0]; curY = p[1];
                long n = System.currentTimeMillis();
                if (n - lastHover < 90) return;
                lastHover = n;
                postHover("type=hover&" + coords(p));
            }
            @Override public void mousePressed(MouseEvent e) {
                double[] p = screenPanel.norm(e);
                if (p == null) return;
                curX = p[0]; curY = p[1];
                if (e.getButton() == MouseEvent.BUTTON3) { postControl("type=key&key=back"); return; }
                if (e.getButton() == MouseEvent.BUTTON2) { postControl("type=key&key=home"); return; }
                if (e.getButton() != MouseEvent.BUTTON1) return;
                down = true;
                postControl("type=down&" + coords(p));
            }
            @Override public void mouseDragged(MouseEvent e) {
                if (!down) return;
                double[] p = screenPanel.norm(e);
                if (p == null) return;
                curX = p[0]; curY = p[1];
                long n = System.currentTimeMillis();
                if (n - lastMove < 30) return;
                lastMove = n;
                postControl("type=move&" + coords(p));
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (!down) return;
                down = false;
                double[] p = screenPanel.norm(e);
                if (p != null) { curX = p[0]; curY = p[1]; }
                postControl("type=up&" + coords(p));
            }
            @Override public void mouseExited(MouseEvent e) {
                if (!down) return;
                down = false;
                postControl("type=up&" + coords(null));
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1 && e.getClickCount() == 2) {
                    postControl(String.format(java.util.Locale.US, "type=dbltap&x=%.5f&y=%.5f", curX, curY));
                }
            }
            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                // Wheel down = scroll down = finger swipe up (negative normalized dy)
                double dy = e.getWheelRotation() > 0 ? -0.20 : 0.20;
                postControl(String.format(java.util.Locale.US, "type=scroll&dy=%.3f", dy));
            }
        };
        screenPanel.addMouseListener(ma);
        screenPanel.addMouseMotionListener(ma);
        screenPanel.addMouseWheelListener(ma);
        frame.getRootPane().registerKeyboardAction(e -> {
            if (screenOnly) setScreenOnly(false);
        }, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    private void installKeyboard() {
        frame.addKeyListener(new KeyAdapter() {
            @Override public void keyTyped(KeyEvent e) {
                if (e.getSource() == textField || Character.isISOControl(e.getKeyChar())) return;
                String s = String.valueOf(e.getKeyChar());
                try { postControl("type=text&text=" + URLEncoder.encode(s, "UTF-8")); } catch (Exception ignored) {}
            }
            @Override public void keyPressed(KeyEvent e) {
                if (e.getSource() == textField) return;
                int code = -1;
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_ENTER: code = 66; break;
                    case KeyEvent.VK_BACK_SPACE: code = 67; break;
                    case KeyEvent.VK_TAB: code = 61; break;
                    case KeyEvent.VK_SPACE: code = 62; break;
                    case KeyEvent.VK_LEFT: code = 21; break;
                    case KeyEvent.VK_RIGHT: code = 22; break;
                    case KeyEvent.VK_UP: code = 19; break;
                    case KeyEvent.VK_DOWN: code = 20; break;
                    case KeyEvent.VK_DELETE: code = 112; break;
                    case KeyEvent.VK_HOME: code = 122; break;
                    case KeyEvent.VK_END: code = 123; break;
                    case KeyEvent.VK_ESCAPE: postControl("type=key&key=back"); return;
                    default: break;
                }
                if (code > 0) { e.consume(); postControl("type=keycode&code=" + code); }
            }
        });
    }

    private void sendText() {
        String t = textField.getText();
        if (t.isEmpty()) return;
        textField.setText("");
        try { postControl("type=text&text=" + URLEncoder.encode(t, "UTF-8")); } catch (Exception ignored) {}
        screenPanel.requestFocusInWindow();
    }

    private void pollLoop() {
        while (running) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(base + "/shot.jpg?token=" + URLEncoder.encode(token, "UTF-8")).openConnection();
                c.setConnectTimeout(2000);
                c.setReadTimeout(2000);
                c.setRequestProperty("Cache-Control", "no-cache");
                int code = c.getResponseCode();
                if (code == 200) {
                    BufferedImage img = ImageIO.read(c.getInputStream());
                    c.disconnect();
                    if (img != null) {
                        current = img;
                        SwingUtilities.invokeLater(() -> {
                            screenPanel.repaint();
                            status.setText("Whole phone screen • " + img.getWidth() + "x" + img.getHeight()
                                    + " • Mouse: click/drag/scroll/right-click=Back • Keyboard: type directly"
                                    + (screenOnly ? " • Esc for controls" : ""));
                        });
                    }
                } else {
                    c.disconnect();
                    final String msg = code == 401 ? "Unauthorized - check token" : code == 403 ? "Blocked (local/paired only)" : "Waiting for phone (" + code + ")";
                    SwingUtilities.invokeLater(() -> status.setText(msg));
                }
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> status.setText("Waiting for phone... (" + e.getMessage() + ")"));
            }
            try { Thread.sleep(90); } catch (InterruptedException ignored) {}
        }
    }

    private void postControl(String query) {
        inputExec.execute(() -> send(query));
    }

    private void postHover(String query) {
        exec.execute(() -> send(query));
    }

    private void send(String query) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(base + "/event?token=" + URLEncoder.encode(token, "UTF-8")).openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(2000);
            c.setReadTimeout(2000);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            c.getOutputStream().write(query.getBytes(StandardCharsets.UTF_8));
            c.getResponseCode();
            c.disconnect();
        } catch (Exception ignored) {}
    }

    public void close() {
        running = false;
        exec.shutdownNow();
        inputExec.shutdownNow();
        frame.dispose();
    }
}
