package com.antigem.mousepad;

public class DeviceInfo {
    public final String id;
    public String name;
    public final String ip;
    public final int tcpPort;
    public final String platform;
    public long lastSeen;

    public DeviceInfo(String id, String name, String ip, int tcpPort, String platform) {
        this.id = id;
        this.name = name;
        this.ip = ip;
        this.tcpPort = tcpPort;
        this.platform = platform;
        this.lastSeen = System.currentTimeMillis();
    }

    public String key() { return ip + ":" + tcpPort; }

    @Override public String toString() {
        return name + "  (" + platform + " • " + ip + ":" + tcpPort + ")";
    }
}
