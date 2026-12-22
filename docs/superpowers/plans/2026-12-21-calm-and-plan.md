# Calm & Plan Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add Calm, Plan (with transition warnings), Scripts and Energy check-in tools to the Arc Reactor launcher.

**Architecture:** Android-free logic classes (`ScheduleItem`, `Scheduler`, `EnergyLog`) carry all rules and are JUnit-tested.
Thin Android classes (activities, one `AlarmReceiver`, a `Store` over SharedPreferences) wire them to the screen and to AlarmManager.
Exactly one alarm is pending at a time: the next event from `Scheduler.next(...)`; firing it posts a notification and schedules the following one.

**Tech Stack:** Java 17, Android SDK 34 (minSdk 26), no AndroidX, `org.json`, `java.time`, JUnit 4 for local tests.

**Spec:** `docs/superpowers/specs/2026-12-21-calm-and-plan-design.md`

## Global Constraints

- Package `com.arcreactor.launcher`; plain Java; no new runtime libraries. Only test dependency: `junit:junit:4.13.2`.
- Visual style: black background, cyan `#4FE3FF`, monospace labels, rounded cyan-stroked buttons (as the existing search box).
- Warnings at **15 min** and **5 min** before each item, plus one at the item's time.
- Breathing: **in 4 s, hold 4 s, out 6 s**. Calm window brightness **0.1**, screen kept on.
- Check-ins at **10:00, 14:00, 19:00**, switchable off. Scale **1 (drained) – 5 (full)**.
- Repeat options: **Today only / Every day / Weekdays / Weekends**.
- Alerts are gentle: notification channels at IMPORTANCE_DEFAULT, short vibration (200 ms), never repeated.
- versionCode 2, versionName "1.1".

## Review Focus

1. A "Today only" item whose time has already passed must never fire and is dropped from the list the next day.
2. An item added less than 15 min ahead: only the warnings still in the future fire (e.g. the 5-min one and the at-time one).
3. Two items at the same time, or a warning landing exactly on "now": no duplicate or skipped notifications (events strictly after `now`).
4. Midnight rollover: at 23:58 with a 00:10 "Every day" item, the 15-min warning (23:55) has passed, so the next event is the 5-min warning at 00:05 tomorrow.
5. Corrupt or empty stored JSON must load as an empty list, not crash the home screen.

---

### Task 1: Schedule model, scheduler and storage encoding

**Files:**
- Modify: `app/build.gradle` (add `testImplementation 'junit:junit:4.13.2'`, version 2 / "1.1")
- Create: `app/src/main/java/com/arcreactor/launcher/ScheduleItem.java`
- Create: `app/src/main/java/com/arcreactor/launcher/Scheduler.java`
- Test: `app/src/test/java/com/arcreactor/launcher/SchedulerTest.java`

**Interfaces:**
- Produces:
  - `ScheduleItem(String label, int minuteOfDay, Repeat repeat, LocalDate onlyOn)`; enum `Repeat {TODAY_ONLY, EVERY_DAY, WEEKDAYS, WEEKENDS}`; `boolean occursOn(LocalDate d)`; `JSONObject toJson()`; `static List<ScheduleItem> listFromJson(String)` (bad/empty → empty list); `static String listToJson(List<ScheduleItem>)`.
  - `Scheduler.Event(LocalDateTime at, Kind kind, ScheduleItem item, int minutesBefore)`; enum `Kind {WARNING, CHECKIN}`.
  - `static Scheduler.Event Scheduler.next(List<ScheduleItem> items, boolean checkins, LocalDateTime now)` — earliest event strictly after `now`, looking up to 8 days ahead; null if none.
  - `static ScheduleItem Scheduler.nextItemToday(List<ScheduleItem> items, LocalDateTime now)` — first item today at or after now's minute, else null.
  - `static List<ScheduleItem> Scheduler.forDay(List<ScheduleItem>, LocalDate)` sorted by time.
  - Constants `int[] WARN_MINUTES = {15, 5, 0}`, `int[] CHECKIN_MINUTES = {600, 840, 1140}`.

- [ ] **Step 1: Write failing tests** `SchedulerTest`: weekday/weekend/today-only `occursOn`; JSON round-trip; `listFromJson("garbage")` is empty; `next` gives 15-min warning at 10:45 for an 11:00 item at 10:00; at 10:50 gives the 5-min one; Review Focus 1, 2, 3 (equal-to-now excluded), 4 (23:58 → 00:05 next day for 00:10 every-day); check-in at 10:00 appears when enabled and no items; `nextItemToday` skips past items.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest` — Expected: compile FAIL.
- [ ] **Step 3: Implement** both classes.
- [ ] **Step 4: Run** `./gradlew :app:testDebugUnitTest` — Expected: PASS.
- [ ] **Step 5: Commit.**

### Task 2: Energy log logic

**Files:**
- Create: `app/src/main/java/com/arcreactor/launcher/EnergyLog.java`
- Test: `app/src/test/java/com/arcreactor/launcher/EnergyLogTest.java`

**Interfaces:**
- Produces: `EnergyLog.Entry(LocalDateTime at, int level)`; `static List<Entry> fromJson(String)` (bad → empty); `static String toJson(List<Entry>)`; `static double[] weekAverages(List<Entry>, LocalDate today)` — index 0 = 6 days ago, 6 = today, `Double.NaN` where no entries; `static List<Entry> trim(List<Entry>, LocalDate today)` keeps the last 30 days.

- [ ] **Step 1: Failing tests:** averages per day, NaN for empty days, entries older than 6 days ignored, round-trip, trim.
- [ ] **Step 2: Run** — FAIL. **Step 3: Implement.** **Step 4: Run** — PASS. **Step 5: Commit.**

### Task 3: Store, alarms and notifications

**Files:**
- Create: `Store.java` (SharedPreferences "calm": keys `schedule`, `energy`, `scripts`, `checkins` (bool, default true)); `Alarms.java` (`static void reschedule(Context)`: computes `Scheduler.next`, sets one alarm; exact via `setExactAndAllowWhileIdle` when `canScheduleExactAlarms()`, else `setAndAllowWhileIdle`; event encoded in intent extras); `AlarmReceiver.java` (handles fired event → `Notifier`, then `reschedule`; also handles `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED` → `reschedule`); `Notifier.java` (channels `plan` "Schedule warnings", `energy` "Energy check-ins"; texts `"In 15 min: <label>"`, `"In 5 min: <label>"`, `"Now: <label>"`, `"How's your energy? Tap to check in."` opening `EnergyActivity`; plan notifications open `PlanActivity`).
- Modify: `AndroidManifest.xml` — permissions `POST_NOTIFICATIONS`, `USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM` (maxSdk 32), `RECEIVE_BOOT_COMPLETED`, `VIBRATE`; receiver; all new activities and the tile service.

**Interfaces:** Consumes Task 1/2. Produces `Store.loadSchedule/saveSchedule`, `loadEnergy/saveEnergy`, `loadScripts/saveScripts (List<String>, defaults from spec when unset)`, `checkinsOn/setCheckins`; `Alarms.reschedule(Context)`.

- [ ] **Step 1:** Implement. **Step 2:** `./gradlew :app:assembleDebug` succeeds. **Step 3:** Commit.

### Task 4: Calm screen + Quick Settings tile

**Files:** Create `BreathView.java` (draws a reactor-style glowing circle; radius from phase: grow 4 s, hold 4 s, shrink 6 s; exposes `static String phaseLabel(long ms)` → "Breathe in" / "Hold" / "Breathe out"), `CalmActivity.java` (brightness 0.1, keep screen on, label under circle, button "Ground me" → steps from the spec one at a time with "Next", ending "Well done." with "Close"), `CalmTileService.java` (label "Calm", opens CalmActivity).
Test: `BreathViewTest` for `phaseLabel` at 0, 3999, 4000, 7999, 8000, 13999, 14000 ms.

- [ ] Steps: failing test → run → implement → run PASS → build → commit.

### Task 5: Plan, Scripts and Energy screens

**Files:** Create `Ui.java` (shared helpers: `dp`, `hudButton(Context, String)`, `title(...)`, CYAN); `PlanActivity.java` (today's list via `Scheduler.forDay`, + button → dialog with TimePicker, label EditText, repeat spinner; long-press → confirm delete; every save calls `Alarms.reschedule`; drops past TODAY_ONLY items on load); `ScriptsActivity.java` (grid of cards; tap → full-screen big text + "Speak" via `TextToSpeech`; + to add; long-press → edit/delete); `EnergyActivity.java` (five buttons 1–5, saves entry + toast "Saved"; 7-day strip drawn from `weekAverages`; switch "Check-in reminders" → `Store.setCheckins` + reschedule).

- [ ] Steps: implement → `assembleDebug` → commit.

### Task 6: Home screen hooks

**Files:** Modify `ReactorView.java` (add `setNext(String)`, drawn under the status line; move hint text up so a button row fits), `MainActivity.java` (row of CALM · PLAN · SCRIPTS · ENERGY buttons at the bottom; on resume and each clock tick compute next-line text `NEXT 11:00 LABEL · IN 25 MIN` / `NOTHING ELSE PLANNED TODAY`; request POST_NOTIFICATIONS once; call `Alarms.reschedule` on create).
Test: `Scheduler.nextLine(List<ScheduleItem>, LocalDateTime)` in SchedulerTest — "IN 25 MIN", "IN 1 H 5 MIN", "NOW", nothing → `NOTHING ELSE PLANNED TODAY`.

- [ ] Steps: failing test → implement → PASS → build → commit.

### Task 7: Release

- [ ] Update README with a "Calm & Plan" section; `./gradlew assembleRelease`; copy APK to `release/ArcReactorLauncher.apk`; screenshot check of home + calm screens if an emulator is unavailable (render views on JVM is not possible — skip and say so); commit; push; draft PR.
