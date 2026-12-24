package com.linkctrl.app;

public class DeviceInfo {
    public String deviceId;
    public String name;
    public String ip;
    public int port;
    public String platform;
    public long lastSeen;
    public boolean trusted;
    public boolean connected;

    public DeviceInfo(String deviceId, String name, String ip, int port, String platform) {
        this.deviceId = deviceId;
        this.name = name;
        this.ip = ip;
        this.port = port;
        this.platform = platform;
        this.lastSeen = System.currentTimeMillis();
    }

    public String key() { return ip + ":" + port; }
}
