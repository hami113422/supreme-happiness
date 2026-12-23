# Autism support features for the Arc Reactor launcher — design

## Why
The user has Asperger's and wants free, always-there help on their Android phone, with AI from
OpenJarvis (free, open source, runs locally). Building into the existing home-screen app means
it is on screen at every press of Home and can't be closed by accident.

## Goals
1. **Calm mode** — one tap: dark screen, reactor becomes a slow breathing guide
   (4s in / 4s hold / 6s out), then a 5-4-3-2-1 grounding walk-through.
2. **Routines** — user-made routines (name + steps + optional start time). Home screen shows
   current step and next step; tap to mark done. A daily reminder notification at the start time.
3. **Ask Jarvis** — paste a message or describe a situation; Jarvis explains what was likely meant
   and suggests a few replies. Talks to OpenJarvis's OpenAI-compatible API
   (`POST {base}/v1/chat/completions`). Default base `http://127.0.0.1:8000` (Termux on the
   phone); changeable in settings to a PC on the same Wi-Fi. Free-form chat also allowed.
4. **Check-in** — tap energy (1-5) and overload (1-5); saved on the phone; history list shows
   recent entries and a 7-day average.

## Non-goals
No cloud accounts, no paid services, no analytics, no data leaving the phone except to the
user's own OpenJarvis address.

## Anti-goals
Nothing loud, flashing or surprising: no sounds by default, soft colours, calm animation.

## Constraints
Existing project: plain Java, no AndroidX, views built in code, minSdk 26, targetSdk 34.
Storage: SharedPreferences + JSON (org.json is built in). Networking: HttpURLConnection on a
background thread. Cleartext HTTP must be allowed (local server) via network security config.
Reminders: AlarmManager inexact daily alarm + notification (POST_NOTIFICATIONS on 13+).

## Approaches
- **A. Build into the launcher (picked)** — always visible, reuses the HUD; cost: launcher gets bigger.
- B. Separate app — cleaner split, but has to be opened deliberately, which defeats the point.
- C. Web page served by OpenJarvis — no Android code, but nothing works without the server.

## Left to the builder
Layout details, wording of prompts to Jarvis, colours within the existing cyan theme.
