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

The animation stops whenever the home screen isn't visible, so it uses no battery in the background.

## Build it yourself

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. It needs Android 8.0 or newer.

## Root tools for OpenJarvis

[jarvis-root](jarvis-root/) gives OpenJarvis root tools on the same phone, and a sentinel that looks after it.

## Coding on the phone

[termux-setup](termux-setup/README.md) is a separate one-paste script that installs dev tools, Claude Code and an optional offline coding model in Termux.
