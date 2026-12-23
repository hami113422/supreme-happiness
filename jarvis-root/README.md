# jarvis-root

Root tools for [OpenJarvis](https://github.com/open-jarvis/OpenJarvis) on your own rooted Android phone, plus a sentinel that looks after the phone in the background. Termux doesn't need root.

**Status: works on one phone,** a Pixel with ReSukiSU and OpenJarvis in Ubuntu. OpenJarvis called `system_status` there and got the battery level. After a restart of the phone the root half came back but the keeper did not. That is fixed but not retried yet. See [What was not tested](#what-was-not-tested) before you rely on it.

## How it fits together

| Part | Runs as | Lives in |
|---|---|---|
| Tool server and sentinel | root, started at boot | `/data/adb/jarvis-root`, which only root can open |
| Keeper, which restarts OpenJarvis | the normal Termux user | `~/jarvis-root` and `~/.jarvis-root` |

OpenJarvis reaches the tool server at `127.0.0.1`. Root runs its own copy of this code and its own copy of Python, so changing files in Termux later doesn't change what root runs.

## Install

You need a 64-bit phone rooted with Magisk, KernelSU, ReSukiSU or APatch, Termux from F-Droid, and OpenJarvis already installed.

**1. In Termux.** No root needed:

```
pkg install -y git python
git clone https://github.com/hami113422/supreme-happiness
bash supreme-happiness/jarvis-root/install.sh
```

**2. As root.** If Termux already has full root, step 1 did this too. Otherwise, use a computer with adb, where the `su` command in `adb shell` has full root:

```
git clone https://github.com/hami113422/supreme-happiness
cd supreme-happiness
adb push jarvis-root /data/local/tmp/
adb shell "su -c 'sh /data/local/tmp/jarvis-root/root-install.sh'"
```

**3. On the phone:**

- If you start OpenJarvis with a fixed list of tools, add the new names first. See [The tool list](#the-tool-list).
- Restart OpenJarvis. It only looks for new tools when it starts.
- Go to **Settings → Apps → Termux → Battery** and choose **Unrestricted**.
- Install **Termux:Boot** from F-Droid and open it once.

Check it with `jarvisctl status` in Termux.

To update, do steps 1 and 2 again. Your settings stay. Repeat both steps if the installer says it changed the port.

### What the root step changes

- Creates `/data/adb/jarvis-root`, with the programs, a private Python (about 40 MB), settings, logs and backups.
- Adds one boot script, `/data/adb/service.d/99-jarvis-root.sh`.
- Starts the tool server and the sentinel.

It reads three values from Termux (the token, the port and the folder to back up) and checks each one. It changes nothing in Termux or OpenJarvis.

### Finding OpenJarvis

The installer looks in plain Termux and in proot-distro Linux environments such as Ubuntu. A `jarvis` command in Termux that only opens a Linux environment is not counted. If it finds more than one, it asks you to choose, for example with `--distro ubuntu`. If OpenJarvis is somewhere else, use `--openjarvis-dir /path/to/.openjarvis`.

### What it changes in OpenJarvis

It adds one server, `jarvis-root`, under `[tools.mcp]` in OpenJarvis's `config.toml`. Servers you already have there stay. The original is saved as `config.toml.before-jarvis-root`. If the file is laid out in a way the installer can't edit safely, it changes nothing and says so. You can then add this to your servers list by hand, with the port and token from `~/.jarvis-root/for-root.json`, and run the installer again:

```json
{"name": "jarvis-root", "url": "http://127.0.0.1:PORT/mcp", "token": "TOKEN"}
```

### The tool list

OpenJarvis can be limited to a fixed list of tools, and then it hides every tool that isn't on it. The list can be `--tools` in the command that starts it, or `tools` under `[agent]` or `enabled` under `[tools]` in `config.toml`. If you have no such list, there is nothing to do.

`jarvisctl tools` prints the names to add, without `root_shell`. A small model works better with a few, such as `system_status`, `toggle` and `brightness`.

The installer warns you about a list in `config.toml`, but it can't see one in a script of your own. If a script of yours writes the list each time OpenJarvis starts, add the names where that script gets them. Changes to the finished list would be lost.

OpenJarvis's `simple` agent can't use tools. Use `jarvis ask --agent orchestrator "how hot is my phone?"`.

## Uninstall

In Termux, `jarvisctl uninstall` takes the server out of OpenJarvis's settings and removes the Termux half. Then remove the root half:

```
adb shell "su -c 'sh /data/adb/jarvis-root/rootctl uninstall'"
```

Add `--purge` to either command to delete that half's settings and logs too. For the root half, that includes your backups.

## The 22 tools

- **Look:** `system_status`, `top_processes`, `list_apps`, `network_status`, `listening_ports`, `security_audit`, `logcat`, `sentinel_events`
- **Apps:** `app_control` (stop, freeze, unfreeze, launch, clear cache, info), `app_permission`, `kill_process`
- **Phone:** `toggle` (Wi-Fi, Bluetooth, mobile data, airplane mode, battery saver, location, Do Not Disturb, stay awake), `brightness`, `cpu_governor`, `free_memory`, `free_storage`, `power` (lock, wake, reboot, shut down)
- **Output:** `screenshot`, `notify`, `speak`, `backup_now`
- **Off by default:** `root_shell`

## The sentinel

It runs as root and checks the phone every 60 seconds.

| When | It does |
|---|---|
| Battery at 20% or less | Turns battery saver on, and off again at 40% or when charging. Dims the screen at 8%. |
| CPU at 75°C or more | Slows the CPU and stops the busiest ordinary app. Restores the speed below 65°C. |
| Less than 400 MB memory or 3 GB storage free | Clears caches |
| New app, or new port open to the network | Sends a notification |
| 3 AM | Backs up OpenJarvis's settings and data, and keeps the last 7 |

A second small program, the keeper, runs as the normal Termux user. It restarts OpenJarvis if it stops, waiting longer each time if it keeps crashing. It waits for the root tools first, because OpenJarvis only looks for tools as it starts. Its boot script stays running, because Android kills what a finished Termux:Boot script leaves behind. If Android closes Termux, the keeper closes too. The sentinel then sends a notification asking you to open Termux and run `jarvisctl start`.

Backups are in `/data/adb/jarvis-root/backups`, which only root can read, because they contain your API keys. Downloaded models and program files are left out.

## Settings

There are two settings files, so that nothing in Termux can loosen what root allows.

- **Root:** `/data/adb/jarvis-root/state/config.json` holds the sentinel's limits, backups, extra protected apps and `allow_root_shell`. Edit it as root.
- **Termux:** `jarvisctl config` opens the port and how OpenJarvis is started. The port must match on both sides, so run both install steps after changing it.

`jarvisctl defaults` shows everything you can set. Add only what you want to change to what is already in the file. For example, in the root file:

```json
{
  "thermal": {"hot_c": 80},
  "protected": ["com.mybank.app"]
}
```

Changes apply within a minute. Other commands:

- In Termux: `jarvisctl status | start | stop | events | logs | tools`. `stop` only stops OpenJarvis from being restarted.
- As root: `sh /data/adb/jarvis-root/rootctl status | start | stop | events | logs`. `stop` turns off the tools and the sentinel until you start them again.

## Who can use the tools

- The server listens only on `127.0.0.1`, so other devices can't reach it.
- It asks Android which app each connection comes from, and hangs up on everything except Termux and root.
- Callers also need a random token. It is kept in Termux's private storage and in the root folder, and other apps can't read either.
- If another app takes the port, the keeper won't start OpenJarvis, because OpenJarvis would send that app the token. If you start OpenJarvis yourself then, it still would. Run both install steps again to get a new port and token.

**Anything running in Termux can still use the tools.** It can, for example, reboot the phone, freeze an ordinary app, take a screenshot, or give an ordinary app camera access. It can't run any command it likes as root.

To hide a tool from OpenJarvis, add `"exclude_tools": ["power"]` to the `jarvis-root` server entry in OpenJarvis's servers file. Reinstalling resets that entry.

## Safety limits

- The Android system, Magisk, KernelSU, ReSukiSU, APatch, Termux and everything running in it, Google Play services, the Arc Reactor launcher, the OpenJarvis apps, and your current home screen and keyboard can't be stopped or frozen. Settings can add to this list but not remove from it.
- Processes owned by the Android system can't be killed.
- App names are checked before they reach a command. Only permissions that Android itself asks you about can be granted, and never to a protected app. Screenshots can only be saved under `/sdcard`.
- `root_shell` refuses to run unless `"allow_root_shell": true` is in the root settings. Turning it on gives everything in Termux full root. Its blocked-words list catches accidents and does not make it safe.
- The private Python is copied from Termux when you install, so install only if you trust what is in Termux at that moment.

## Tests

From this folder, with Python 3.11 or newer. Some tests are skipped unless you run them as root, and one needs gcc:

```
python -m unittest discover -s tests -t .
```

### What was tested

- Every safety limit above, the sentinel rules and the keeper, using made-up phone output.
- Both halves of the installer and uninstaller on a Linux computer, in a temporary folder.
- The installed boot script, running the tool server as root there, used through OpenJarvis's own code (commit `7a012dd`, 22 December 2026). A different user with the right token was cut off. This was a manual check and is not in the test suite.

### What was not tested

On the Pixel, both halves installed, the root half started at boot, and `system_status` worked. The parts most likely to need adjusting are:

- **Android commands.** Phone makers and Android versions differ, especially for `toggle`, `notify`, `speak`, `cpu_governor` and temperature sensors.
- **The keeper after a phone restart**, with the fixed boot script.
- **SELinux** when it is set to enforce its rules, and how each root app starts the boot script.
- **Battery use** of the sentinel over a full day.

If something fails, `jarvisctl events` and `rootctl logs` show what happened.
