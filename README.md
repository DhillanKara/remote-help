# Remote help

A tiny Android TV app that keeps a TV reachable for remote support. It makes sure two things
stay on:

- **Wireless debugging** (`adb_wifi_enabled`), so the TV can be reached with ADB.
- **The Tailscale VPN**, so the TV is reachable from anywhere on the tailnet.

It checks both at boot and every 15 minutes, and switches on whichever is off. Opening the app
shows the state:

![Remote help screen with both checks on](docs/screenshot.png)

Each line is green when good, amber while starting or looking, and red when off. One press of
**Enable remote help** switches on both. The button greys out at 2/2.

## How it works

| Piece | What it does |
|---|---|
| `Remote.java` | Reads and sets wireless debugging. Detects a connected VPN through `ConnectivityManager`. Starts Tailscale with its `com.tailscale.ipn.CONNECT_VPN` intent to `com.tailscale.ipn/.IPNReceiver` |
| `BootReceiver.java` | On boot or app update: runs the check, schedules a one-off retry once the network is up, and schedules the 15-minute persisted job |
| `EnableJob.java` | The job: runs the same check |
| `MainActivity.java` | The screen. Finds the TV's own debug address and port through mDNS (`_adb-tls-connect._tcp`) |

No Gradle and no libraries. It assumes Tailscale is the only VPN on the device.

## Requirements on the TV

- Developer options switched on.
- Tailscale installed, signed in, and allowed to run as a VPN once (Android's VPN prompt).
- A one-time permission grant over ADB, since apps can't request it themselves:

```bash
adb shell pm grant app.remotehelp.tv android.permission.WRITE_SECURE_SETTINGS
```

## Build

Needs the Android SDK (build-tools and `platforms/android-36`) and a JDK 17+. On Windows, Git
Bash with Android Studio's bundled JDK works.

```bash
./build.sh            # writes build/RemoteHelp.apk
adb install build/RemoteHelp.apk
adb shell pm grant app.remotehelp.tv android.permission.WRITE_SECURE_SETTINGS
adb shell am start -n app.remotehelp.tv/.MainActivity   # open once: schedules the 15-minute check
```

A fresh install stays in Android's "stopped" state, which receives no broadcasts, until the app
is opened once. Opening it (or a reboot) schedules the check. Later updates with `adb install -r`
keep the job and the permission.

`build.sh` signs with `../../Keys/remote-help.keystore` and creates it on first run. The keystore
is not in this repo. Keep it safe, because updates must be signed with the same key or Android
refuses them (you'd have to uninstall first).
