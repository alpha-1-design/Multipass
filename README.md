# MultiPass

A quiet focus app for Android. You decide how long the distracting apps get each day. When the time is up, MultiPass covers the app with a full-screen block. Your escape PIN grants one emergency pass of 10 minutes per app per day.

When a few rules are not enough, **Lockdown** covers the whole phone for a fixed stretch. The **reading room** and **focus videos** give you somewhere calmer to go instead of scrolling back into the same apps.

MultiPass is local-first: no account, no analytics, no cloud. Everything stays on your phone.

Current version: **1.1**.

## What it does

- **Daily limits** for endless feeds, video apps, chat apps, or anything else you choose.
- **Time windows** so work apps stay open during work hours.
- **Focus sessions** that also block incoming calls, so a 25-minute block isn't interrupted.
- **Quiet hours** when nothing distracting gets through.
- **A full-screen block** that quotes back the note you wrote for the rule.
- **An emergency pass** — 10 minutes, once a day, per app. A focus session on an endless-feed app has no exit at all.
- **Lockdown** for exams, deadlines, and retreats.
- **A reading room** with two short original books and your own imported `.txt` files.
- **A small focus-video shelf** with curated talks and study streams, played inside the app.

## App tiers

To get you started, apps are grouped by how they tend to pull at your attention:

- **Endless feeds** — TikTok, Instagram, Facebook, X, Snapchat, Reddit — start at **5 minutes a day**.
- **Heavy apps** — YouTube, Netflix, Twitch — start at **15 minutes a day**.
- **Chat apps** — WhatsApp, Telegram, Slack — are asked one question first: *Do you use this for work?* Work apps stay open during your work hours.
- **Needed apps** — phone, bank, maps, camera, settings — are never limited.

You can change any of this. Nothing is locked to the defaults.

## How blocking works

Android does not let one app stop another app from opening. MultiPass uses the same approach as other blockers:

1. A foreground service polls `UsageStatsManager` every 1.2 seconds and reads which app came to the front. Usage access is required.
2. `PolicyEngine` checks the rules for that app and time of day.
3. If the app should be blocked, MultiPass draws a full-screen overlay (`SYSTEM_ALERT_WINDOW`) above it and takes the taps.

The overlay is not an activity, so Android's background-activity limits do not kill it. Wrong PINs get exponential backoff that survives a reboot, because the counter is stored on the device. The guard notification deliberately has **no Stop button** — turning the guard off is a decision made on the Settings tab, behind the PIN.

## Protected screens

The Apps and Settings tabs can undo the whole plan: remove rules, change limits, stop the guard, or swap the PIN. So they sit behind a keypad that asks for your escape PIN. The lock lifts while MultiPass is in the foreground and goes back up the moment you leave it. Changing an existing PIN still asks for the old one first.

## Lockdown

For exam week, a deadline, or a retreat. Pick a length (30 minutes to 24 hours) and an optional "why" note. Every app on the phone gets covered for that whole stretch — no passes, no per-app escapes, no PIN on the overlay. Reboots do not end it, because the end time is stored, not counted in memory.

The block screen still leaves two doors open: the reading room and the focus videos. Ending a lockdown early means opening MultiPass and holding a button. It is possible, but never accidental.

Optionally, MultiPass can be granted device admin for one policy only — force-lock — so starting a lockdown switches the screen off immediately. No wipe, no password rules, nothing else.

## The reading room

Two short works ship with the app: *Attention Is a Muscle* and *Small Hours*. Both were written for MultiPass. You can also import any plain-text book you own through the system file picker; MultiPass copies it into its private storage, so no storage permission is needed. Reading position and text size are saved per book.

The reading room opens from Settings, and from the block screen during a lockdown.

## Focus videos

A small shelf of productivity talks and study streams, plus any video you add by pasting a link. Videos play inside MultiPass through YouTube's official privacy-enhanced embed player (`youtube-nocookie.com`). There is no search, no feed, and no recommendations. The WebView only allows YouTube's player domain, so this screen cannot turn into a browser.

The `INTERNET` permission exists for this feature and nothing else. Videos stream through YouTube's player; nothing is downloaded or re-hosted.

## First run

1. Welcome, then the two permissions, each with a short explanation.
2. MultiPass lists your apps, endless feeds first, with today's use time.
3. One short question set per chosen app: work use, what it costs you, when the allowance may be used.
4. A plan screen — hold **Hold to commit** for about a second.
5. Set your escape PIN.

## Build

```bash
./gradlew :app:assembleDebug
```

Requires JDK 17 and Android SDK 34. The APK lands in `app/build/outputs/apk/debug/app-debug.apk`. The GitHub Actions workflow `.github/workflows/build-apk.yml` also builds debug and release APKs.

## Home-screen widget

Add the MultiPass widget to your home screen to see today's remaining time, any active focus countdown, and your top limited apps without opening the app. It refreshes every 15 minutes and immediately after a rule or session change. If usage access is off, the widget includes a button to grant it.

## Privacy

Everything stays on the phone. No account, no analytics, no cloud. App names and use times come from Android's usage log. The PIN is stored as a salted SHA-256 hash in EncryptedSharedPreferences. The only network request the app can make is loading video playback inside the focus-video player.

## License

MultiPass is free software under the [GPL-3.0](LICENSE). The two bundled books are original writing for MultiPass, so the licensing stays clean.

## F-Droid checklist

- GPL-3.0 license file at the root.
- No non-free dependencies. The YouTube integration is the standard embeddable player, not a proprietary SDK.
- No tracking, no analytics, no ads.
- `INTERNET` is the only network permission, used only by the focus-video player.
- `QUERY_ALL_PACKAGES` is required by the core function: listing installed apps to build rules. It is declared with its rationale.
- Signed release APKs are produced by CI on every tag.

## Limits

A block screen is a strong fence, not a jail. Someone who removes the overlay permission, force-stops the app, or uninstalls it can get past it. Some phone makers also kill background services unless battery optimisation is turned off. Lockdown has the same limits: it covers apps while the guard is alive, not the operating system itself.