# Calm & Plan — design

Approved by the user on 2026-12-21.

## Why

The user has Asperger's syndrome and wants tools on their Android phone that help with daily life:
fewer overload moments, fewer surprise transitions, less uncertainty about what to say.
They want the help to be always present and to act on its own (arrive on time without being opened).

## Goals

- Help is one tap from the home screen, every time Home is pressed.
- Reminders arrive by themselves, on time, and survive restarts and app updates.
- Everything stays on the phone: no accounts, no internet, no tracking.

## Non-goals

- No medical or diagnostic claims. No legal (ADA) accommodation features.
- No background service that runs all the time (Android would require a permanent notification).
- No cloud sync or sharing.

## Anti-goals (would be a failure even if it works)

- Noisy, startling or frequent alerts. Every alert is gentle: short vibration, default-quiet sound channel.
- Busy screens. Each screen does one thing, in large clear text.
- Guilt: missed check-ins are never nagged about or counted against the user.

## Approaches considered

1. **Extend the existing Arc Reactor launcher (chosen).** It is already the phone's home screen,
   so the tools are always visible, and alarms registered by it fire even when it's not open.
2. A separate app. It has to be opened deliberately, which works against "always there".
3. A permanently running background service. Needs a permanent notification, costs battery,
   and Android may still kill it. Scheduled alarms give the same "autonomous" result without that.

## What gets built (all in the existing Java launcher, no new libraries)

### Home screen
- A **"NEXT:" line** under the status line: the next schedule item today and how long until it,
  e.g. `NEXT 11:00 LEAVE FOR APPOINTMENT · IN 25 MIN`. When nothing is left today: `NOTHING ELSE PLANNED TODAY`.
- A row of four buttons near the bottom, styled like the HUD: **CALM · PLAN · SCRIPTS · ENERGY**.

### Calm (overload button)
- Opens a full-screen, dimmed screen (window brightness ~10%, screen kept on).
- A glowing reactor-style circle grows and shrinks: **in 4 s, hold 4 s, out 6 s**, with the word to do shown in big text.
- Button **"Ground me"** goes to 5-4-3-2-1 grounding, one prompt at a time with a Next button:
  5 things you can see, 4 you can touch, 3 you can hear, 2 you can smell, 1 you can taste. Then "Well done."
- Also available from anywhere as a **Quick Settings tile "Calm"** (my call: lets it work when you're inside another app).

### Plan (visual schedule + transition warnings)
- List of today's items sorted by time. **+** adds an item: time, label, repeat (Today only / Every day / Weekdays / Weekends).
- Long-press an item to delete it.
- **Warnings 15 minutes and 5 minutes before** each item, plus one at the time itself:
  gentle notification with a short vibration, e.g. "In 15 min: Leave for appointment".
- Alarms are rescheduled after reboot, time/time-zone change and app update.

### Scripts (phrase cards)
- Grid of cards. Defaults: "I need a few minutes of quiet." · "Can you write that down for me?" ·
  "I'm finding this too loud. Can we move somewhere quieter?" · "Please give me a moment to think before I answer." ·
  "I don't understand. Can you say it another way?" · "I'm feeling overloaded and need to leave for a bit."
- Tap a card: shows it full-screen in huge text to show someone, with a **Speak** button (phone's built-in text-to-speech; my call, for when talking is hard).
- **+** adds a card; long-press edits or deletes.

### Energy check-in
- Notifications at **10:00, 14:00 and 19:00** ask "How's your energy?" (my call on times); tapping opens the check-in.
- Check-in screen: five big buttons, 1 (drained) to 5 (full). Saves with timestamp.
- Below: a **7-day strip**, one bar per day showing that day's average, empty for days with none.
- Check-in reminders can be turned off with a switch on that screen.

## Technical calls (mine)

- Plain Java, no AndroidX, matching the existing code. Data in SharedPreferences as JSON (`org.json`).
- One alarm at a time: a pure-Java `Scheduler` computes the next due event (warning or check-in);
  the receiver posts the notification and schedules the next one. Exact alarms via `USE_EXACT_ALARM`
  (fine for a sideloaded app); falls back to inexact if not allowed.
- `POST_NOTIFICATIONS` is requested on first launch (Android 13+).
- Pure logic (scheduling, repeat rules, energy averages, storage encoding) lives in Android-free classes with JUnit tests.
- Version goes to 1.1; the README gets a "Calm & Plan" section; a fresh APK goes in `release/`.

## Left to the builder
Exact colors/spacing within the existing cyan HUD style; notification channel names; wording of small labels.
