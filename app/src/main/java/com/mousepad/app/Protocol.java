package com.mousepad.app;

public class Protocol {
    public static final int UDP_PORT = 17830;
    public static final int TCP_PORT_DEFAULT = 17831;
    public static final String MAGIC = "LINKCTRL1";

    // UDP discovery
    public static final String D_HELLO = "HELLO";       // HELLO|name|tcpPort|deviceId|platform
    public static final String D_BYE = "BYE";

    // TCP messages (line based, | delimited)
    public static final String M_PAIR_REQUEST = "PAIR_REQUEST"; // PAIR_REQUEST|deviceId|name|platform|code
    public static final String M_PAIR_ACCEPT = "PAIR_ACCEPT";   // PAIR_ACCEPT|deviceId|name
    public static final String M_PAIR_REJECT = "PAIR_REJECT";   // PAIR_REJECT|reason
    public static final String M_CONNECT_NOTICE = "CONNECT_NOTICE"; // CONNECT_NOTICE|deviceId|name
    public static final String M_DISCONNECT = "DISCONNECT";     // DISCONNECT|reason
    public static final String M_KICK = "KICK";                 // KICK|reason
    public static final String M_PING = "PING";
    public static final String M_PONG = "PONG";
    public static final String M_CHAT = "CHAT";                 // CHAT|text
    public static final String M_FILE_META = "FILE_META";       // FILE_META|name|size
    public static final String M_FILE_ACCEPT = "FILE_ACCEPT";
    public static final String M_FILE_REJECT = "FILE_REJECT";
    public static final String M_REMOTE_TEXT = "REMOTE_TEXT";   // REMOTE_TEXT|text
    public static final String M_REMOTE_KEY = "REMOTE_KEY";     // REMOTE_KEY|keycode
    public static final String M_REMOTE_TAP = "REMOTE_TAP";     // REMOTE_TAP|xPct|yPct
    public static final String M_REMOTE_BACK = "REMOTE_BACK";
    public static final String M_REMOTE_HOME = "REMOTE_HOME";

    public static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n");
    }
    public static String unesc(String s) {
        if (s == null) return "";
        return s.replace("\\n", "\n").replace("\\p", "|").replace("\\\\", "\\");
    }
}
