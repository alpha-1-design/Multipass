# MultiPass — Multiple Passwords Lock Screen (Material You)

A native Android **Material 3 (Material You)** app that lets you register **4 or more
passwords** (as many as you like) for your phone's lock screen. Any one of your registered
passwords unlocks the device. Passwords are stored only on-device, hashed with
**SHA-256 + per-password salt**, and never leave the phone.

## How it works

1. **Set up MultiPass** in the app: add your first password (a minimum of 4 passwords is
   recommended before enabling).
2. Go to **Settings → Security → App lock / Lock extra apps** (name varies by OEM:
   Samsung = *Lock additional apps*, Xiaomi/HyperOS = *App Lock*, OnePlus/ColorOS/OxygenOS =
   *App Lock*, Motorola = *Secure Folder/Privacy Lock*).
3. Select **MultiPass**. The OEM framework now shows MultiPass every time the device wakes.
4. MultiPass opens its **lock overlay**. Enter *any* of your registered passwords to unlock.
5. To return home without unlocking, use the system **Back** gesture (locks again immediately).

> Why this approach? Android does not allow third-party apps to replace the system PIN/pattern
> credential store (`Keyguard`) — that is reserved for Device Admin / Device Owner roles.
> The supported, Play-compliant way to gate the whole device with custom credentials is the
> OEM "App Lock" mechanism pointed at a Material You lock screen like this one.
> `DevicePolicyManager.resetPassword()` was removed for third-party apps in Android 5+, so it
> is intentionally not used here.

## Features (Material You)

- Dynamic color from your wallpaper via `DynamicColors` (Android 12+), graceful fallback theme otherwise
- Large expressive type scale, filled tonal buttons, rounded 28dp surfaces, FAB, snackbars
- Unlimited password slots (add/remove anytime, min. 1 enforced before activation tips)
- Optional biometrics (fingerprint / face through `BiometricPrompt`) as an additional unlock method
- Lock overlay shown whenever the app comes to the foreground after being backgrounded
- Anti-tamper: failed-attempt throttling, no password hints, entries never persisted in UI state

## Project layout (Kotlin + Jetpack Compose)

```
app/src/main/java/com/multipass/lockscreen/
  MainActivity.kt           # hosts NavHost (setup screen <-> lock screen)
  data/PasswordVault.kt     # SHA-256+salt hashing, EncryptedSharedPreferences storage
  data/PasswordEntry.kt     # model: id, label, hash, salt, createdAt
  data/AppPrefs.kt          # settings (biometrics enabled, session locked state)
  ui/theme/Theme.kt         # Material You dynamic theme
  ui/setup/SetupScreen.kt   # manage the list of passwords
  ui/lock/LockScreen.kt     # unlock overlay (password field + biometric button)
  util/AttemptThrottle.kt   # exponential backoff after failures
```

## Build

Requires Android SDK 34+. From the project root:

```bash
./gradlew :app:assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

(No Android SDK is present in this workspace, so the sources are provided ready to open in
Android Studio, which will fetch Gradle/AGP/Compose dependencies automatically.)

## Security notes

- Passwords are compared against `SHA-256(salt || password)`; salts are random 16-byte values.
- The vault lives in `EncryptedSharedPreferences` backed by the Android Keystore.
- This protects against casual shoulder-surfing and shared-device use. It is **not** a
  replacement for the hardware-backed system credential — keep your system PIN enabled too.


## v2 — the full vision (Tecno Spark 30C edition)

- **4–6 chained security stages** (your choice, your order): Password → Spoken word → Secret question → Fingerprint/face → PIN. Every stage must pass before the phone opens. Reorder/add/remove in the **Stages** tab.
- **Voice lock**: record your secret word 3 times; an *offline* MFCC voiceprint matcher (cosine similarity ≥ 0.86, no Google services, no network) decides on the lock screen.
- **Secret questions**: only-you-know questions; answers are salted + SHA-256 hashed inside Keystore-backed encrypted storage.
- **Intruder trap**: every failed stage silently fires a 4-shot front-camera burst saved to **Gallery → MultiPass Intruders**, each tagged with timestamp, failure reason and device model. Toggle in the **Look** tab.
- **Ultra-clean lock screen**: live clock, stage-progress dots, frosted glass card over your **custom wallpaper** (Photo Picker) or a Material You gradient fallback.
- **Passwords tab**: unlimited shared password slots (recommend 4+), any one passes the PASSWORD stage. A slot labeled `PIN` powers the numeric PIN stage.

### Build & run
1. Open `/workspace` in Android Studio → Sync → Run on your Spark 30C (Android 13/14 Go, minSdk 26).
2. Grant mic + camera when asked; enroll passwords, voice word, questions; pick a wallpaper.
3. Wire it into HiOS: **Settings → Security → App Lock → MultiPass** so this screen appears on wake. Keep your system PIN as the outer layer.

> Note: third-party apps cannot overwrite the hardware Keyguard credential store; App-Lock overlay is the supported way to get exactly this flow on Tecno/HiOS.
