# Arc Reactor Launcher

An Android home-screen (launcher) app. The home screen is an animated, glowing arc reactor with a HUD around it: the time, the date, a battery arc and a status line.

## Install

1. Copy `release/ArcReactorLauncher.apk` to your phone and open it. Allow installs from that source when Android asks.
2. Press **Home** and pick **Arc Reactor → Always**.
   If Android doesn't ask, go to **Settings → Apps → Default apps → Home app → Arc Reactor**.

Your phone now opens it every time you press Home.

## Use

- **Tap the core** or **swipe up** to open the app drawer, which has a search box.
- **Tap an app** to open it. **Long-press an app** to see its app-info page.
- **Long-press the reactor** to open Android's home-app setting, where you can switch back to your old launcher.
- Press **Back** or **Home** to close the drawer.

## Calm & Plan

Four buttons along the bottom of the home screen give you tools for hard moments. Everything stays on your phone: there are no accounts and no internet.

- **CALM**: dims the screen and shows a glowing circle to breathe with (in 4, hold 4, out 6). **Ground me** walks you through 5-4-3-2-1 grounding, one step at a time. You can also add a **Calm** tile to Quick Settings (swipe down twice, tap the pencil, drag in *Calm*) to open it from any app.
- **PLAN**: your day, item by item. Tap **+ Add to plan** to choose a time, a name and when it repeats (today only, every day, weekdays or weekends). Long-press an item to delete it. The home screen always shows the next one, for example `NEXT 11:00 LEAVE · IN 25 MIN`.
- **Warnings arrive by themselves**: a gentle buzz 15 minutes before, 5 minutes before and at the time. They keep working after a restart. Tap **Warnings** on the Plan screen to choose 30 & 10, 15 & 5, 10 & 2, or 5 minutes before.
- **SCRIPTS**: ready-made phrases to read out, show to someone in big text, or have the phone **speak**. Tap **+ New card** to add your own. Long-press a card to edit or delete it.
- **ENERGY**: tap 1 (drained) to 5 (full). The bars show your last 7 days. The app asks at 10:00, 14:00 and 19:00. Tap a time to change it, or turn the reminders off with the switch.

Everything works with **TalkBack**, Android's screen reader: buttons are announced as buttons, double-tap the reactor to open your apps (double-tap and hold to switch home apps), the breathing word is read out as it changes, and the energy chart is read out day by day.

The first time you open the app, allow notifications so the warnings can reach you. If they're off, the Plan and Energy screens show a notice with a button to turn them on.

| Home | Calm | Plan | Scripts | Energy |
|---|---|---|---|---|
| ![](docs/screenshots/1-home.png) | ![](docs/screenshots/2-calm.png) | ![](docs/screenshots/3-plan.png) | ![](docs/screenshots/4-scripts.png) | ![](docs/screenshots/5-energy.png) |

The animation stops whenever the home screen isn't visible, so it uses no battery in the background.

## Build it yourself

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleRelease
```

Run the tests (including the screenshot renders in `app/build/screens`) with `./gradlew :app:testDebugUnitTest`.

The APK is written to `app/build/outputs/apk/release/app-release.apk`. It needs Android 11 or newer.

## Coding on the phone

[termux-setup](termux-setup/README.md) is a separate one-paste script that installs dev tools, Claude Code and an optional offline coding model in Termux.
