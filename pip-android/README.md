# Pip for Android (MVP)

A baby pet that notices doom-scrolling, nudges you toward the Bible, your book or your project,
puts limited apps to bed when their time is up, and keeps your daily tasks on track.

## What it does
- **Limits:** pick apps (TikTok, Instagram…) and a daily limit. Lowering works now; raising or removing waits until tomorrow.
- **Bedtime lock:** at the limit Pip sends you home and shows a lock screen. No snooze.
- **Nudges:** after 10 minutes non-stop, 15 swipes in a row, scrolling back to rewatch, or the 3rd open of the day.
- **Grow:** time in your chosen Bible app counts automatically; book and project use a timer.
- **Tasks:** plan your day, star major tasks, aim for 80% with every major one done. Link a task to Bible/book/project time and Pip ticks it off. Share a note (e.g. Samsung Notes) to "Add to Pip tasks" to import lines.
- **Growth:** XP, levels and a streak; Pip grows from Baby to Kid to Grown.

## Install the test build
1. On GitHub, open **Actions → Pip Android build**, pick the latest green run, download **pip-debug-apk**, unzip it.
2. Copy `app-debug.apk` to your phone and open it (allow installing from that app when asked).
3. Open Pip and tap **Open Accessibility settings**, then turn on Pip.
   If the switch is greyed out: Settings › Apps › Pip › ⋮ › **Allow restricted settings**, then try again.

## Build locally
Android Studio (or JDK 17 + Android SDK 35): `./gradlew assembleDebug`

## Privacy
Pip only sees which app is in front and scroll direction in apps you limit. It does not read screen
content and nothing leaves the phone.

## Fonts

Headings use Bricolage Grotesque and body text uses DM Sans, both under the SIL Open Font License 1.1
(free to use and ship inside apps). The files are in `app/src/main/res/font/`.
