# MousePad - Native Android Mouse Pad

## 📋 Quick Installation

### 1. Prerequisites
- Android phone (Android 5.0+)
- Linux computer (Ubuntu, Debian, Arch, etc.) or Windows PC
- Both devices on the **same Wi-Fi network**
- File manager that can install APKs (e.g., Files, Solid Explorer)

### 2. Install Android App
```bash
# Option A: Download from GitHub release
1. Go to: https://github.com/xdguyissocoo/mousepad-android/releases/tag/v1.0
2. Download: MousePad.apk (full) or MousePad-Lite.apk (lite)
3. Open the APK with your file manager
4. Tap "Install" (enable "Unknown apps" if prompted)

# Option B: Build from source
1. git clone https://github.com/xdguyissocoo/mousepad-android.git
2. cd mousepad-android
3. ./build.sh lite    # Builds MousePad-Lite.apk
# or: ./build.sh       # Builds MousePad.apk
```

### 3. Install Linux Host Server
```bash
# Option A: Build from source (included in repo)
1. cd mousepad-android/linux
2. ./build.sh          # Compiles linux/mousepad-server
# Or manually: gcc -o linux/mousepad-server linux/src/mousepad-server.c -lpthread

# Option B: Pre-compiled (if available in release)
# Just run: ./linux/mousepad-server
```

### 4. Connect & Use
```bash
# 1. Start the Linux host
./linux/mousepad-server

# 2. On Android, open MousePad app
# 3. It will auto-connect
# 4. Drag finger to move cursor
# 5. Use +/- to adjust sensitivity (0.1x to 3.0x)
```

---

# 📱 Android App Installation

## From GitHub Release

1. Open your web browser on your phone or PC
2. Go to: **https://github.com/xdguyissocoo/mousepad-android/releases/tag/v1.0**
3. Click **MousePad.apk** (full features) or **MousePad-Lite.apk** (lite mode, no accessibility service)
4. The file will download to your phone's `Downloads` folder
5. Open the file with your file manager (Files, Downloads, etc.)
6. Tap **Install**
7. If prompted "Blocked" → Go to **Settings → Security → Unknown apps** → Allow your file manager
8. Wait for installation to complete
9. Tap **Open** to launch the mouse pad app

## From Source (Build Yourself)

```bash
# Clone and build
git clone https://github.com/xdguyissocoo/mousepad-android.git
cd mousepad-android
./build.sh lite     # Creates build/MousePad-Lite.apk
# or: ./build.sh     # Creates build/MousePad.apk

# Install the APK
# locate: build/MousePad.apk or build/MousePad-Lite.apk
# Open it with your file manager and install
```

---

# 💻 Linux Host Server Installation

## From This Repository

```bash
# 1. Clone the repo
git clone https://github.com/xdguyissocoo/mousepad-android.git
cd mousepad-android

# 2. Build the Linux host
cd linux
chmod +x build.sh
./build.sh

# 3. You should now have: linux/mousepad-server
ls -la linux/mousepad-server
# -rwxr-xr-x 1 user user XXXXX Dec XX XXXX linux/mousepad-server
```

## Manual Compile (No git)

```bash
# Navigate to the Linux source
cd /path/to/mousepad-download/linux

# Compile with GCC
gcc -o mousepad-server src/mousepad-server.c -lpthread

# Make executable (if needed)
chmod +x mousepad-server
```

## Run the Server

```bash
# Start the server
./linux/mousepad-server

# Expected output:
=== MousePad Linux Host ===
UDP Discovery on port 17830
TCP Listening on port 17831
Sensitivity: 1.0x (change with env var or code)
Press Ctrl+C to stop
```

### To Stop the Server

Press `Ctrl+C` in the terminal where it's running.

---

# 🔗 How It Connects

## Network Requirements
- Both Android + Linux must be on the **same Wi-Fi network**
- No internet required - purely local network
- Firewall may need to allow ports 17830 (UDP) and 17831 (TCP)

## Connection Process

1. **Linux host starts** → Listens on UDP 17830 + TCP 17831
2. **Android app opens** → Broadcasts "I'm MousePad, find me"
3. **Linux receives broadcast** → Sees Android on the network
4. **Android initiates TCP** → Connects to Linux port 17831
5. **Connection established** → Cursor control works instantly

## Protocol (What Sends)

| Message | Meaning |
|---------|---------|
| `T|xPct|yPct` | Move cursor to x%, y% (percentages 0.0-1.0) |
| `K|keyCode` | Press Android keycode |
| `B` | Press Back |
| `H` | Press Home |
| `C|text` | Send chat message |

Example: `T|0.5|0.75` → Move cursor to middle-right, 75% down

---

# 🛠️ Troubleshooting

## Common Issues

| Problem | Solution |
|---------|----------|
| "Disconnected - on same Wi-Fi network" | Both devices must be on **same Wi-Fi**. Guest networks, separate bands (2.4GHz vs 5GHz), or different routers won't work. |
| No devices found | - Ensure both on same Wi-Fi<br>- Check firewall allows ports 17830/17831<br>- Restart the Linux host |
| Cursor doesn't move | - Sensitivity might be too low/high<br>- Adjust with +/- buttons in the Android app<br>- Try 1.0x default |
| App crashes on start | - Re-install the APK<br>- Ensure Android 5.0+<br>- Check "Unknown apps" permission |
| Connection drops | - Move closer to Wi-Fi router<br>- Restart both devices<br>- Check router doesn't disconnect idle devices |

## Ports Used
- **UDP 17830**: Discovery broadcasts (Android finds Linux)
- **TCP 17831**: Mouse events (Android sends cursor movements)

## Need Help?
- Check the [GitHub Issues](https://github.com/xdguyissocoo/mousepad-android/issues)
- Verify both devices have the latest app version
- Ensure no VPN is blocking local network traffic

---

# 📦 What's Included

```
mousepad-android/
├── README.md                 # You are here
├── build.sh                 # Build Android APKs
├── linux/
│   ├── build.sh            # Build Linux host
│   └── src/mousepad-server.c  # C source
├── app/                     # Android Java source
├── build/                   # Built APKs & intermediates
│   ├── MousePad.apk        # Full mode (69KB)
│   └── MousePad-Lite.apk   # Lite mode (53KB)
└── dist/                    # Release-ready files
```

---

# 📄 License

This project is based on the LINKCTRL protocol and is open source.
See the repository for licensing details.