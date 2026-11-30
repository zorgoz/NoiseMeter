# NoiseMeter

Native Kotlin Android application for displaying ambient noise on a vertical dB gauge. The
app samples the microphone while visible, applies a persisted one-point calibration, and
supports configurable green/orange/red boundaries. The defaults move from green to orange
at 55 dB for a quiet classroom and to red at 80 dB for a loud room. The gauge uses a black
background with rounded, spaced segments.

The reading is an estimated level derived from normalized microphone PCM amplitude. Use a
trusted sound level meter and the in-app calibration dialog when an absolute dB reference
is needed; device microphones and gain handling vary.

## Requirements

- Podman and an Android SDK Platform Tools installation containing host `adb`
- A physical Android device with USB debugging enabled
- No Android Studio installation is required

## Build in Podman

Build the development container once:

```powershell
podman build -t noisemeter-android -f Containerfile .
```

Build the debug APK (the container only builds; host `adb` talks to the device):

```powershell
podman run --rm -v "${PWD}:/workspace" -v noisemeter-gradle-cache:/root/.gradle -v noisemeter-android-cache:/root/.android -w /workspace noisemeter-android ./gradlew :app:assembleDebug
```

The named Gradle and Android volumes keep dependencies and the debug signing key stable
between container runs. Do not mount or forward USB/adb into the build container.

## Install and launch on a physical device

Run these commands on the host:

```powershell
adb devices
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.zorgoz.noisemeter.debug/com.zorgoz.noisemeter.MainActivity
```

The manifest declares the runtime `RECORD_AUDIO` permission. Future microphone
measurement and calibration work should request it at runtime before starting capture.

## Release signing

Production release signing uses an untracked `.signing/keystore.properties` file. Keep the
referenced keystore in `.signing/` as well; `.signing/` and keystore files are ignored by
Git. The properties file contains `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`.
Back up the generated keystore and credentials in secure local storage because a lost key
cannot be recovered or replaced for an existing application.

With the local signing files present, build the signed production APK with:

```powershell
podman run --rm -v "${PWD}:/workspace" -v noisemeter-gradle-cache:/root/.gradle -v noisemeter-android-cache:/root/.android -w /workspace noisemeter-android ./gradlew :app:assembleRelease
```

## Scaffold configuration

- `compileSdk` and `targetSdk`: 36
- `minSdk`: 23
- Kotlin/JVM target: 2.0.21 / Java 17
- Default orange boundary: 55 dB (quiet classroom to elevated noise)
- Default red boundary: 80 dB (loud noise room)

`MainActivity` coordinates the permission and screen lifecycle. `AmbientNoiseMeter` owns
the `AudioRecord` worker, `NoisePreferences` persists calibration and zone settings, and
`DbGaugeView` renders active segments. Calibration is stored as an additive correction
(`reference dB - measured dB`) and applied to every sample.
