# Arc Reactor Launcher

An Android home-screen (launcher) app. The home screen is an animated, glowing arc reactor with a HUD around it: the time, the date, a battery arc and a status line.

It also has four helpers that are always one tap away on the home screen, built for days when the world is a lot:

| Button | What it does |
|---|---|
| **CALM** | Dims the screen and shows a breathing circle (in 4 s, hold 4 s, out 6 s). **GROUNDING** walks you through 5-4-3-2-1: things you see, feel, hear, smell, taste. |
| **ROUTINE** | Make routines as a list of steps, with an optional daily start time. The home screen shows the step you're on and the next one, and **tapping that strip ticks the step off**. Steps reset at midnight. A quiet reminder (no sound) appears at the start time. |
| **JARVIS** | Talks to your own **OpenJarvis** AI. **DECODE**: paste a message or describe a situation, and Jarvis explains what was probably meant and suggests a few replies. **TALK**: ask anything, like breaking a task into steps or what to say on a call. Long-press a reply to copy it. |
| **CHECK-IN** | Tap your energy (1–5) and how overloaded you feel (1–5), plus an optional note. Shows your 7-day average and recent entries. If overload is 4 or 5, it offers Calm mode. |

Everything is free. Everything is stored only on your phone. The only thing sent anywhere is what you type into Jarvis, and it goes only to the OpenJarvis address you set.

## Install

1. If you have the earlier version installed, uninstall it first (this build is signed with a different key, so Android won't install it on top).
1. Copy `release/ArcReactorLauncher.apk` to your phone and open it. Allow installs from that source when Android asks.
2. Press **Home** and pick **Arc Reactor → Always**.
   If Android doesn't ask, go to **Settings → Apps → Default apps → Home app → Arc Reactor**.
3. The first time you save a routine with a start time, Android asks whether to allow notifications. Say yes if you want reminders.

## Use

- **Tap the core** or **swipe up** to open the app drawer, which has a search box.
- **Tap an app** to open it. **Long-press an app** to see its app-info page.
- **Tap the routine strip** to tick off the current step. **Long-press it** to open Routines.
- **Long-press the reactor** to open Android's home-app setting, where you can switch back to your old launcher.
- Press **Back** or **Home** to close the drawer.

The animation stops whenever the home screen isn't visible, so it uses no battery in the background.

## Setting up OpenJarvis (free)

[OpenJarvis](https://open-jarvis.github.io/OpenJarvis/) is a free, open-source AI that runs on your own hardware. Everything in the app except **JARVIS** works without it.

### Option A: on a PC (easiest, fastest)

On a Windows, Mac or Linux computer on the same Wi-Fi as your phone:

```
# 1. Install Ollama from https://ollama.com, then:
ollama pull qwen3:1.7b

# 2. Install OpenJarvis (needs git and uv: https://docs.astral.sh/uv/)
git clone https://github.com/open-jarvis/OpenJarvis.git
cd OpenJarvis
uv sync --extra server
uv run jarvis init

# 3. Start it so the phone can reach it
uv run jarvis serve --host 0.0.0.0 --port 8000
```

Find the PC's local IP address (for example `192.168.1.20`). On the phone, open **JARVIS → SETTINGS** and enter `http://192.168.1.20:8000`.

### Option B: on the phone itself (Termux)

Install [Termux](https://f-droid.org/packages/com.termux/) from F-Droid, then:

```
pkg install git python uv ollama
ollama serve &
ollama pull qwen3:0.6b
git clone https://github.com/open-jarvis/OpenJarvis.git
cd OpenJarvis
uv sync --extra server
uv run jarvis init
uv run jarvis serve --port 8000
```

Keep Termux open in the background. The app's default address, `http://127.0.0.1:8000`, already points to it. Phones are slow at running AI models, so use a small model like `qwen3:0.6b` and expect answers to take a while. This option hasn't been tested on a real phone, so if a step fails, use Option A.

If Jarvis can't be reached, the app says so and tells you what to check.

## Build it yourself

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew testDebugUnitTest      # 31 tests: logic and every screen
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. It needs Android 8.0 or newer.

To render each screen to PNG files for a visual check: `./gradlew testDebugUnitTest -PshotsDir=/some/folder`.
