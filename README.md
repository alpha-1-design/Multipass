# MultiPass

A focus lock for Android. You give a few apps a short daily allowance. When the
allowance is gone, MultiPass covers the app with a full-screen block. Only your
escape PIN opens it again, for 5 minutes.

When a few rules are not enough, **Lockdown** covers the whole phone for a
fixed time — and the **reading room** and **focus videos** give you something
better to do with the hours you free up.

This replaces the old lock-screen app. The passwords, the stage flow and the
intruder camera are gone. The new job is screen time.

## The idea

- **Endless feeds** (TikTok, Instagram, Facebook, X, Snapchat, Reddit) start at
  **5 minutes a day**.
- **Heavy apps** (YouTube, Netflix, Twitch) start at **15 minutes a day**.
- **Chat apps** (WhatsApp, Telegram, Slack) get a question first: *Do you use
  this for work?* If yes, they stay open in your work hours and close after.
- **Needed apps** (phone, bank, maps, camera, settings) are never limited.

Each rule can also have a time window (for example 18:00–22:00), quiet hours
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
throttle (15 s, then longer) that **survives reboots**, because the counter is
persisted. One emergency of 10 minutes is allowed per app per day; a focus
session on an endless-feed app has no exit at all.

The guard notification deliberately has **no Stop button**. Turning the guard
off is a decision: it lives on the Settings tab, behind the PIN.

## Protected screens

The Apps tab and the Settings tab can undo the whole plan — remove rules,
change limits, disable the guard, swap the PIN. So they sit behind a keypad
that asks for your escape PIN. The lock lifts while the app is in the
foreground and re-applies the moment it is backgrounded. Changing an existing
PIN asks for the old one first, even after the gate is open.

## Lockdown

For the critical hours — exam week, a deadline, a retreat. Pick a length
(30 minutes to 24 hours) and an optional "why" note, and every app on the
phone gets covered for the whole time. No passes, no per-app escapes, no PIN
on the overlay. Reboots do not end it: the end time is stored, not a countdown
in memory.

The block screen still offers two doors that are part of MultiPass itself:
the reading room and the focus videos. Ending a lockdown early means opening
MultiPass and holding a button — possible, but never accidental.

Optionally, MultiPass can be granted device admin for one policy only,
force-lock, so starting a lockdown also switches the screen off immediately.
No wipe, no password rules, nothing else.

## The reading room

Two short works ship with the app — *Attention Is a Muscle* and *Small
Hours* — written for MultiPass. You can import any plain-text book you own
with the system file picker (no storage permission); books are copied into
the app's private storage. Reading position and text size are saved per book.
Reachable from Settings, and from the block screen during a lockdown.

## Focus videos

A small, curated shelf of productivity talks and study streams (TEDx talks by
Chris Bailey and Cal Newport, two 24/7 study-radio streams), plus any video
you add yourself by pasting a link. Everything plays **inside** MultiPass
through YouTube's official privacy-enhanced embed player
(`youtube-nocookie.com`). There is no search, no feed, no recommendations, and
the player's WebView refuses to navigate anywhere outside YouTube's player —
so this screen cannot become a browser or a rabbit hole.

The `INTERNET` permission exists for exactly this feature and nothing else.
MultiPass complies with YouTube's Terms of Service: videos stream through
their own player; nothing is ever downloaded or re-hosted.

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

Everything stays on the phone. No account, no analytics, no cloud. App names
and use times are read from Android's usage log. The PIN is stored as a salted
SHA-256 hash in EncryptedSharedPreferences. The only network traffic the app
can ever make is loading video playback inside the focus-video player.

## License

MultiPass is free software under the [GPL-3.0](LICENSE). The two bundled
books are original writing for MultiPass, so the licensing stays clean.

## F-Droid

The repo is prepared for F-Droid review:

- License file at the root (GPL-3.0), no non-free dependencies — the YouTube
  integration is the standard embeddable player, not a proprietary SDK.
- No tracking, no analytics, no ads. `INTERNET` is the only network
  permission, used solely by the focus-video player.
- `QUERY_ALL_PACKAGES` is required by the app's core function (listing the
  user's installed apps to build rules) and is declared with its rationale.
- Signed release APKs are produced by CI on every tag.

## Limits of the approach

A block screen is a strong fence, not a jail. A user who removes the overlay
permission, force-stops the app, or uninstalls it can get past it. Some phone
makers also kill background services unless you turn off battery optimisation.
Lockdown has the same limits — it covers apps while the guard lives, not the
operating system itself.
