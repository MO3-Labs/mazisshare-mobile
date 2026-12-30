# mazisShare Mobile

mazisShare Mobile is the Android app for fast, ad-free torrent downloads and local Wi-Fi file transfer with [mazisShare Desktop](https://github.com/MO3-Labs/mazisshare-desktop). It is built on MazisTorrent and includes a dedicated **Share** tab with Send and Receive modes.

- Ad-free torrent downloads on Android
- Send completed torrents and other files to Linux over local Wi-Fi
- Receive files from the Linux desktop
- Nearby device discovery on port `7421/udp`
- HTTP transfers on port `7420/tcp`
- Built with Kotlin, Jetpack Compose, Material 3, and libtorrent4j

## Requirements

### For installing the release APK

- Android 8.0 (API 26) or newer
- Wi-Fi connection shared with the Linux desktop
- Permission to install apps from your browser or file manager

### For building from source

- JDK 17
- Android SDK Platform 35
- Android SDK Build-Tools 35.0.0
- Android SDK Platform-Tools (`adb`)
- Internet access for Gradle dependencies

Android Studio Ladybug or newer is recommended, but the command-line build works with the Android SDK tools alone.

## Install

### Option 1: Install the release APK

Download the latest APK from the [releases page](https://github.com/MO3-Labs/mazisshare-mobile/releases/latest):

```bash
curl -L -o mazisshare-mobile.apk \
  https://github.com/MO3-Labs/mazisshare-mobile/releases/latest/download/mazisshare-mobile.apk
```

Install it with ADB on a connected phone:

```bash
adb install -r mazisshare-mobile.apk
```

Or open the downloaded APK on the phone, allow **Install unknown apps** for the app you are using, and tap **Install**. The app is named **MazisTorrent** on the home screen and its share feature is called **mazisShare Mobile** inside the app.

### Option 2: Build and install from source with Gradle

1. Install JDK 17 and the Android SDK command-line tools.
2. Install the required SDK packages:

```bash
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
```

3. Clone the repository and point Gradle at your Android SDK:

```bash
git clone https://github.com/MO3-Labs/mazisshare-mobile.git
cd mazisshare-mobile
export ANDROID_HOME="$HOME/Android/Sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
```

You can also create a `local.properties` file instead of setting `ANDROID_HOME`:

```properties
sdk.dir=/absolute/path/to/Android/Sdk
```

4. Build the debug APK:

```bash
./gradlew assembleDebug
```

The APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

5. Install it on an emulator or USB-connected phone:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If `./gradlew` is not executable, run `chmod +x gradlew` first.

### Option 3: Build and run in Android Studio

1. Open Android Studio and select **Open**.
2. Choose the cloned `mazisshare-mobile` folder.
3. Wait for Gradle sync to finish. Android Studio can install any missing SDK components listed in the project.
4. Select an emulator or connected device and press **Run**.

The build uses `compileSdk 35`, `minSdk 26`, and `targetSdk 35`.

## Run and pair with the desktop

1. Install and start [mazisShare Desktop](https://github.com/MO3-Labs/mazisshare-desktop) on a Linux computer connected to the same Wi-Fi network.
2. Open **MazisTorrent** on the phone.
3. Grant notification permission when prompted. For torrent downloads, allow the storage access requested by the app.
4. Open the **Share** tab in the bottom navigation bar.
5. Under **Nearby Devices**, select the Linux desktop. If it is not discovered automatically, add its IP address manually.
6. Use **Receive** to accept files sent from the desktop, or **Send** to pull files from the desktop.

On the desktop, received files are stored in `~/Downloads/MazisShare`. Allow these ports through the Linux firewall if discovery or transfers fail:

- `7420/tcp` for HTTP transfers
- `7421/udp` for nearby device discovery

For an Android emulator running on the same machine as the desktop app, bridge both ports:

```bash
adb reverse tcp:7420 tcp:7420
adb reverse tcp:7421 tcp:7421
```

## Torrent downloads

- Tap **+** on the Torrents tab and paste a magnet link or choose a `.torrent` file.
- Tap a torrent to view details, trackers, files, and transfer speed.
- Completed torrents appear in the Share tab under **Torrents** for one-tap sending to the desktop.

## Tests and checks

Run the JVM unit tests:

```bash
./gradlew testDebugUnitTest
```

Run the full local build check:

```bash
./gradlew testDebugUnitTest assembleDebug
```

The unit tests cover magnet URI parsing, storage checks, and formatting helpers. The release APK in GitHub Releases is built from the same source version declared in `app/build.gradle.kts`.

## Troubleshooting

### `SDK location not found`

Set `ANDROID_HOME` or create `local.properties` with `sdk.dir=/absolute/path/to/Android/Sdk`, then retry the build.

### `Unsupported class file major version`

Install JDK 17 and make sure `JAVA_HOME` points to it:

```bash
export JAVA_HOME="$HOME/.jdks/jdk-17"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
```

### The desktop does not appear in Nearby Devices

- Confirm both devices use the same Wi-Fi network.
- Make sure the desktop app is running and `7420/tcp` plus `7421/udp` are allowed through its firewall.
- Enter the desktop IP address manually in the mobile app.
- On an emulator, run the `adb reverse` commands above.

### The APK will not install

- Confirm the phone runs Android 8.0 or newer.
- Enable **Install unknown apps** for the browser or file manager opening the APK.
- If a different version is already installed, uninstall it first or use `adb install -r`.

## Project layout

```text
app/src/main/java/org/mazistorrent/app/
  engine/       torrent engine, magnet parsing, and models
  service/      foreground download service
  share/        mazisShare protocol, discovery, and transfer manager
  storage/      download paths and storage checks
  ui/           Compose screens for torrents, sharing, and settings
app/src/test/   local JVM unit tests
```
