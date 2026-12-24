package com.antigem.mousepad;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * LINKCTRL-compatible local discovery / pairing plus a compact binary UDP
 * datagram channel for sub-millisecond mouse deltas.
 */
public final class Protocol {
    private Protocol() {}

    public static final int UDP_DISCOVERY_PORT = 17830;
    public static final int TCP_PAIR_PORT = 17831;
    public static final int UDP_INPUT_PORT = 17834;

    public static final String MAGIC = "LINKCTRL1";

    // UDP discovery (LINKCTRL compatible)
    public static final String D_HELLO = "HELLO";
    public static final String D_BYE = "BYE";

    // TCP line messages (LINKCTRL compatible, '\n' terminated)
    public static final String M_PAIR_REQUEST = "PAIR_REQUEST";   // |id|name|platform|code
    public static final String M_PAIR_ACCEPT = "PAIR_ACCEPT";     // |id|name|token
    public static final String M_PAIR_REJECT = "PAIR_REJECT";     // |reason
    public static final String M_CONNECT_NOTICE = "CONNECT_NOTICE";
    public static final String M_DISCONNECT = "DISCONNECT";
    public static final String M_KICK = "KICK";
    public static final String M_PING = "PING";
    public static final String M_PONG = "PONG";
    public static final String M_MPAD = "MPAD";                   // TCP fallback: |token|type|dx|dy|btn

    // Fast binary UDP packet (28 bytes, big-endian)
    public static final int PKT_LEN = 28;
    public static final byte[] PKT_MAGIC = new byte[]{'M', 'P', 'A', 'D'};
    public static final byte EV_MOVE = 1;
    public static final byte EV_DOWN = 2;
    public static final byte EV_UP = 3;
    public static final byte EV_PING = 4;
    public static final byte EV_PONG = 5;

    public static final int BTN_LEFT = 1;
    public static final int BTN_RIGHT = 2;
    public static final int BTN_MIDDLE = 4;

    public static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n");
    }

    public static String unesc(String s) {
        if (s == null) return "";
        return s.replace("\\n", "\n").replace("\\p", "|").replace("\\\\", "\\");
    }

    public static long tokenToLong(String token) {
        if (token == null || token.length() < 16) return 0L;
        try {
            return Long.parseUnsignedLong(token.substring(0, 16), 16);
        } catch (Exception e) {
            return 0L;
        }
    }

    /** seq is unsigned 16-bit; incremented by caller. */
    public static byte[] buildPacket(int seq, byte type, int dx, int dy, int btn, long tokenLo) {
        byte[] b = new byte[PKT_LEN];
        System.arraycopy(PKT_MAGIC, 0, b, 0, 4);
        b[4] = 1; // version
        b[5] = type;
        b[6] = (byte) ((seq >>> 8) & 0xff);
        b[7] = (byte) (seq & 0xff);
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN);
        bb.putInt(8, dx);
        bb.putInt(12, dy);
        bb.putInt(16, btn);
        bb.putLong(20, tokenLo);
        return b;
    }

    public static byte[] buildPing(long nowMs, int seq, long tokenLo) {
        byte[] p = buildPacket(seq, EV_PING, (int) (nowMs >>> 32), (int) nowMs, 0, tokenLo);
        return p;
    }

    public static long pingTimeMs(byte[] p) {
        ByteBuffer bb = ByteBuffer.wrap(p).order(ByteOrder.BIG_ENDIAN);
        return ((long) bb.getInt(8) << 32) | (bb.getInt(12) & 0xffffffffL);
    }

    public static boolean isMpadPacket(byte[] p) {
        return p != null && p.length >= PKT_LEN
                && Arrays.equals(Arrays.copyOf(p, 4), PKT_MAGIC)
                && p[4] == 1;
    }
}
