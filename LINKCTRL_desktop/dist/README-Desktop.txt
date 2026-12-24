LINKCTRL Desktop (Windows / Linux / macOS)
=========================================

This is the LINKCTRL desktop companion app (local network mode).
It now also shows a PHONE CONTROL LINK (local web page) so your phone can view and control the PC screen on the same Wi-Fi.
It works on Windows, Linux, and macOS as long as Java 8+ is installed.

Requirements
- Java 8 or newer installed (https://adoptium.net)

How to run
- Windows: double-click run-linkctrl-windows.bat (or run: java -jar LINKCTRL-Desktop.jar)
- Linux: run ./run-linkctrl-linux.sh (or: java -jar LINKCTRL-Desktop.jar)
- macOS: double-click run-linkctrl-mac.command (or: java -jar LINKCTRL-Desktop.jar)

How to use PC screen control
1. Start LINKCTRL Desktop on your PC.
2. On the same Wi-Fi, open the "Phone control link" shown in the app on your phone browser.
3. Enter the token shown by the desktop app.
4. You will see the PC screen and can tap/type to control it.

Notes
- Local mode: keep devices on the same Wi-Fi/LAN.
- Allow firewall prompts for Java on first run (TCP 17831, UDP 17830, TCP 17832).
- Features included: local device discovery, pairing approval, connection notifications, chat/remote text channel, owner Kick Stranger/Disconnect, and phone-browser screen view/control.
- Screen control uses local HTTP + Java Robot screenshot/click/key injection (best on Windows/macOS/Linux desktop with GUI).

