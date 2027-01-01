# AllMyBatteries Android Helper

[简体中文](README.zh-CN.md) · [Download APK](https://allmybatteries.jylljy.com/android-helper/) · [GitHub Releases](https://github.com/LAgagggggg/AllMyBatteriesAndroidHelper/releases/latest) · [Protocol](PROTOCOL.md)

See the battery level and charging status of an Android phone or tablet in [AllMyBatteries](https://allmybatteries.jylljy.com/) on your Apple devices. The helper shares readings over local Wi-Fi without an account or a cloud relay.

<img src="docs/dashboard.png" width="260" alt="Battery level, sharing status and last read time on Android">

## Connect a device

1. Connect both devices to the same trusted Wi-Fi network with IPv4.
2. Install the APK from [Releases](https://github.com/LAgagggggg/AllMyBatteriesAndroidHelper/releases) on Android 7 or later and open it once. Sharing starts automatically.
3. In AllMyBatteries on your Apple device, open **Add Device → Experimental Devices → Android**. Allow local network access, then select the Android device.
4. Check **Last read** on Android. This records the last successful response to any client. Tap **Device name** to choose a name.

**Upgrading from 1.0?** The official signing key changed in 1.1. Uninstall 1.0 before installing 1.2. Uninstalling clears local settings and you may need to add the device again. If you already have 1.1, you can upgrade directly.

## Bluetooth X Track (experimental)

On devices that support BLE advertising, turn on **Bluetooth X Track** and grant Nearby devices access if prompted. AllMyBatteries links the device automatically the next time it reads the battery over Wi-Fi. The app then uses the latest battery percentage from Bluetooth or Wi-Fi. Charging status still requires Wi-Fi.

For Bluetooth-only tracking, look for the Android system Bluetooth name in the Bluetooth device picker. This creates a separate device and needs no Wi-Fi. If the name exceeds 29 UTF-8 bytes, shorten it in Android settings and restart sharing.

Bluetooth sharing is off by default. While enabled, nearby devices can see the system Bluetooth name and random identifier and read the percentage without pairing. Switching Bluetooth X Track off and on changes the identifier and the next Wi-Fi reading updates the link automatically. Pause sharing to stop both Wi-Fi and Bluetooth.

## Privacy

**Pause sharing before joining a public network.** Anyone who can reach the listener can read the device name, model, Android ID, battery level and charging status. The protocol uses unencrypted HTTP without pairing or authentication. Pausing stops the listener and Bonjour advertisement and persists across restarts.

## Troubleshooting

- **Device missing** — Check local network permission on the Apple device. Guest networks, client isolation and some VPNs can block Bonjour or HTTP. Confirm both devices can communicate over Wi-Fi.
- **Stops after reboot** — Tap **Start on boot** and check whether the system has an autostart setting. Unlock the device after restarting. If you force-stop the app, open it again.
- **Stops when locked** — Check **Battery optimization** and **Connection help**. Allowing background activity can increase power use. Notifications are optional.

## Build and test

Use JDK 21, Android SDK platform 37.0 and build tools 36.0.0. Set `ANDROID_HOME` or configure the SDK in Android Studio.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
# With a dedicated Android test device connected to IPv4 Wi-Fi
./gradlew connectedDebugAndroidTest
```

The debug APK is in `app/build/outputs/apk/debug/`. The release build is unsigned. Use a separate test device or profile for development builds. A differently signed build cannot update an official installation.

To check an official 1.2 APK, run `apksigner verify --print-certs AllMyBatteriesHelper-1.2.apk`. The signing certificate SHA-256 fingerprint is `45c3e8ad5d27baa66b61c18613956f1761835ff05c3c5802aa7dac2490177320`.

## Contributing and license

For bug reports, include your Android version, device model and steps to reproduce. Remove device identifiers, names and network addresses from logs and screenshots.

The helper source code is available under the [MIT License](LICENSE). The AllMyBatteries name and logo identify the official app. The license grants no trademark rights. Third-party dependencies retain their own licenses.
