# MultiPass

A focus lock for Android. You give a few apps a short daily allowance. When the
allowance is gone, MultiPass covers the app with a full-screen block. Only your
escape PIN opens it again, for 5 minutes.

This replaces the old lock-screen app. The passwords, the stage flow and the
intruder camera are gone. The new job is screen time.

## The idea

- **Endless feeds** (TikTok, Instagram, Facebook, X, Snapchat, Reddit) start at
  **5 minutes a day**.
- **Heavy apps** (YouTube, Netflix, Twitch) start at **15 minutes a day**.
- **Chat apps** (WhatsApp, Telegram, Slack) get a question first: *Do you use
  this for work?* If yes, they stay open in your work hours and close after.
- **Needed apps** (phone, bank, maps, camera, settings) are never limited.

Each rule can also have a time window (for example 18:00-22:00), quiet hours
(closed from 22:00 to 07:00), and a note that says why the rule exists. The
block screen shows that note back to you.

## How the block works

Android has no API that stops an app from opening. MultiPass does what other
blockers do:

1. A foreground service polls `UsageStatsManager` every 1.2 s and reads the
   app that came to the front (usage access is required).
2. It asks `PolicyEngine` if that app is allowed now.
3. If not, it draws a full-screen overlay (`SYSTEM_ALERT_WINDOW`) above the app
   and takes every tap.

The overlay is not an activity, so Android background-activity limits do not
apply. The only exit is the escape PIN on our own keypad. Wrong PINs get a
throttle (15 s, then longer). One emergency of 10 minutes is allowed per app per
day; a focus session on an endless-feed app has no exit at all.

## First run

1. Welcome, then the two permissions with an explanation of each.
2. The app lists your apps, endless feeds first, with today's use time.
3. One short question set per chosen app: work use, what it costs you, when the
   allowance may be used.
4. A plan screen; you hold **Hold to commit** for about a second.
5. You set the escape PIN.

## Build

```bash
./gradlew :app:assembleDebug
```

Requires JDK 17 and Android SDK 34. The APK lands in
`app/build/outputs/apk/debug/app-debug.apk`. The GitHub Actions workflow
`.github/workflows/build-apk.yml` builds debug and release APKs too.

## Privacy

Everything stays on the phone. No account, no network calls, no analytics.
App names and use times are read from Android's usage log. The PIN is stored as
a salted SHA-256 hash in EncryptedSharedPreferences.

## Limits of the approach

A block screen is a strong fence, not a jail. A user who removes the overlay
permission, force-stops the app, or uninstalls it can get past it. Some phone
makers also kill background services unless you turn off battery optimisation.
