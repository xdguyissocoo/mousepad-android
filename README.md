# MousePad - Native Android Mouse Pad

## Android APK
- `build.sh` - Build script (lite mode, no accessibility service)
- `LINKCTRL-Lite.apk` - Mouse pad app (53KB)

## Linux Host Server
- `linux/src/mousepad-server.c` - C server that handles TCP/UDP protocol
- `linux/build.sh` - Build with `./linux/build.sh`
- `linux/mousepad-server` - Compiled binary

## How It Works

### Android Mouse Pad
- Fullscreen touch pad covering entire screen
- Drag finger to move PC cursor
- +/- buttons adjust sensitivity (0.1x to 3.0x)
- Sends `M_REMOTE_TAP` protocol via local TCP

### Linux Host
- Listens on UDP port 17830 (discovery)
- Listens on TCP port 17831 (mouse events)
- Reads tap coordinates, applies sensitivity
- Moves cursor on Linux (requires X11/Wayland integration)

### Connection
1. Run Linux host: `./linux/mousepad-server`
2. Install Android APK from release
3. Ensure both on same Wi-Fi
4. Open Android app - auto-discovers Linux host
5. Connect and control cursor

### Protocol
- `T|xPct|yPct` - Remote tap (percentages 0.0-1.0)
- Sensitivity multiplies the movement
