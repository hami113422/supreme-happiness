# Autism Support Features Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add Calm mode, Routines, Ask Jarvis (OpenJarvis) and Check-in to the Arc Reactor launcher.

**Architecture:** Pure-Java logic classes (no Android imports beyond org.json) hold all rules and are
unit-tested on the JVM. Thin Activities build their views in code (matching MainActivity) and store
data in SharedPreferences as JSON strings. The home screen gets a 4-button bar and a routine strip.

**Tech Stack:** Java 17, Android SDK 34 (no AndroidX), JUnit 4 + org.json for JVM tests.

**Spec:** `docs/superpowers/specs/2026-12-23-autism-support-design.md`

## Global Constraints
- minSdk 26, targetSdk 34, no AndroidX, no new runtime dependencies.
- Default OpenJarvis base URL `http://127.0.0.1:8000`; endpoint `/v1/chat/completions`.
- Breathing: 4 s in, 4 s hold, 6 s out (14 s cycle).
- Check-in scales 1–5. No sounds. Cyan theme `#4FE3FF` on black.
- All data stays on the phone, except requests to the user's own OpenJarvis URL.

## Review Focus
- OpenJarvis not running → Ask Jarvis shows a plain "can't reach Jarvis at <url>" message with setup hint, no crash. (JarvisClientTest.errorMessageForConnectionRefused)
- OpenJarvis returns an error JSON or unexpected body → readable message. (JarvisClientTest.parseErrorBody)
- Routine with zero steps or all steps done → strip shows "All done" / nothing, no index crash. (RoutineTest.allDone, emptyRoutine)
- Corrupt/empty saved JSON → treated as empty list. (RoutineTest.fromJsonGarbage, CheckInTest.fromJsonGarbage)
- Base URL typed with trailing slash or without http:// → normalised. (JarvisClientTest.normaliseUrl)

---

### Task 1: Test setup + Breathing
**Files:** Modify `app/build.gradle` (testImplementation junit 4.13.2, org.json 20231013). Create `app/src/main/java/com/arcreactor/launcher/Breathing.java`, test `app/src/test/java/com/arcreactor/launcher/BreathingTest.java`.
**Produces:** `Breathing.phase(float seconds) -> int` (0 in,1 hold,2 out); `Breathing.scale(float seconds) -> float` 0..1 (rising in, 1 on hold, falling out); `Breathing.label(int phase) -> String` ("Breathe in","Hold","Breathe out"); `Breathing.secondsLeft(float seconds) -> int`.
- [ ] Tests: phase(0)=0, phase(4.5)=1, phase(9)=2, phase(14.1)=0; scale(0)=0, scale(4)=1, scale(6)=1, scale(14)≈0; secondsLeft(1.2)=3.
- [ ] Run `./gradlew testDebugUnitTest` → fail; implement; pass; commit.

### Task 2: Routine model
**Files:** Create `Routine.java`, `RoutineTest.java`.
**Produces:** `Routine{String name; int hour=-1, minute; List<String> steps; Set<Integer> done; String doneDay}`;
`static List<Routine> listFromJson(String)` (garbage/null → empty); `static String listToJson(List<Routine>)`;
`int currentStep(String today)` (-1 when all done or no steps; resets `done` if `doneDay`≠today);
`void markDone(int i, String today)`; `static Routine active(List<Routine>, String today, int nowMinutes)` = the routine with latest start time ≤ now that isn't finished, else first unfinished untimed one, else null.
- [ ] Tests: round trip; garbage → empty; currentStep progresses; new day resets; allDone → -1; emptyRoutine → -1; active picks 07:00 over 06:00 at 07:30.
- [ ] Implement, pass, commit.

### Task 3: Check-in model
**Files:** Create `CheckIn.java`, `CheckInTest.java`.
**Produces:** `CheckIn{long time; int energy; int overload; String note}`; `listFromJson`, `listToJson` (newest first, max 200 kept); `static double[] average(List<CheckIn>, long now, int days)` → {energy, overload}, NaN when none.
- [ ] Tests: round trip, cap at 200, average over 7 days excludes older, garbage → empty.
- [ ] Implement, pass, commit.

### Task 4: Jarvis client
**Files:** Create `JarvisClient.java`, `JarvisClientTest.java`.
**Produces:** `static String normaliseUrl(String)` ("192.168.1.5:8000/" → "http://192.168.1.5:8000"); `static String buildRequest(String model, String systemPrompt, List<String[]> history /*role,text*/)` JSON; `static String parseReply(String body) throws IOException` (choices[0].message.content; error.message → IOException); `static String errorMessage(Exception, String url)`; `String send(...)` via HttpURLConnection, 120 s read timeout; `static final String SOCIAL_PROMPT, CHAT_PROMPT`.
- [ ] Tests: normaliseUrl cases; buildRequest has model + messages in order with system first; parseReply ok; parseErrorBody; errorMessageForConnectionRefused mentions url and "jarvis serve".
- [ ] Implement, pass, commit.

### Task 5: Screens + home integration
**Files:** Create `Ui.java` (shared styled button/text/panel helpers, `dp`), `CalmActivity.java`, `BreathingView.java`, `RoutinesActivity.java`, `AskJarvisActivity.java`, `CheckInActivity.java`, `ReminderReceiver.java` (notification + reschedule; also handles BOOT_COMPLETED), `res/xml/network_security_config.xml`. Modify `AndroidManifest.xml`, `MainActivity.java` (bottom bar CALM/ROUTINE/ASK JARVIS/CHECK-IN, routine strip tap = mark step done), `ReactorView.java` (hint text moved up), `README.md`.
- [ ] `./gradlew assembleRelease` succeeds; copy APK to `release/ArcReactorLauncher.apk`.
- [ ] Smoke test on emulator if available; otherwise build only. Commit.
