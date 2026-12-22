# jarvis-root

Root tools for [OpenJarvis](https://github.com/open-jarvis/OpenJarvis) on your own rooted Android phone, plus a sentinel that looks after the phone in the background.

**Status: not yet installed on a real phone.** A first try on a Pixel with ReSukiSU stopped partway, because Termux's root had its powers removed. The problems that try found are fixed, but not retried yet. See [What was not tested](#what-was-not-tested) before you rely on it.

## Install

You need a phone rooted with Magisk, KernelSU, ReSukiSU or APatch, Termux from F-Droid, and OpenJarvis already installed.

1. In your root app, allow Termux under **Superuser**. KernelSU-based apps such as ReSukiSU can give Termux root with its powers removed. If the installer says so, give Termux's profile full capabilities. Anything in Termux can then control the whole phone.
2. In Termux:
   ```
   pkg install -y git python
   git clone https://github.com/hami113422/supreme-happiness
   bash supreme-happiness/jarvis-root/install.sh
   ```
3. Restart OpenJarvis. It only looks for new tools when it starts.
4. Go to **Settings → Apps → Termux → Battery** and choose **Unrestricted**.
5. Install **Termux:Boot** from F-Droid and open it once.

Check it with `jarvisctl status`.

The installer checks root, Python and your OpenJarvis settings first, and stops before changing anything if one of them is a problem. Running it again updates the add-on and keeps your settings.

### Where OpenJarvis lives

The installer works this out itself:

| OpenJarvis is in | How the tools connect |
|---|---|
| Plain Termux | OpenJarvis starts the tool server directly |
| A proot-distro Linux environment, such as Ubuntu | The tool server runs in Termux, on `127.0.0.1:8765` or the next free port, locked with a random token. The phone's real `su` may not work inside the Linux environment. |

A `jarvis` command in Termux that only opens a Linux environment is not counted. If it finds more than one, it asks you to choose with `--distro ubuntu` or `--distro termux`. If OpenJarvis is somewhere else, use `--openjarvis-dir /path/to/.openjarvis`.

### What it changes in OpenJarvis

It adds one server, `jarvis-root`, under `[tools.mcp]` in OpenJarvis's `config.toml`. Servers you already have there stay, whether they are written in the file or kept in a separate JSON file. The original is saved as `config.toml.before-jarvis-root`. If the file is laid out in a way the installer can't edit safely, it changes nothing and says so. In plain Termux you can then add this to your servers list by hand:

```json
{"name": "jarvis-root", "command": "/data/data/com.termux/files/usr/bin/jarvis-root-mcp", "args": []}
```

OpenJarvis's `simple` agent can't use tools. Use `jarvis ask --agent orchestrator "how hot is my phone?"`.

## Uninstall

```
jarvisctl uninstall
```

This stops everything, takes the server out of OpenJarvis's settings, and removes the boot scripts and program files. Your other tool servers stay. Add `--purge` to also delete your settings, logs and backups. It needs root, because one boot script belongs to root.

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

A second small program, the keeper, runs as the normal Termux user. It restarts OpenJarvis if it stops, waiting longer each time if it keeps crashing. If Android closes Termux, the keeper closes too. The sentinel then sends a notification asking you to open Termux and run `jarvisctl start`.

Backups are in `/data/adb/jarvis-root/backups`, which only root can read, because they contain your API keys. Downloaded models and program files are left out.

## Settings

`jarvisctl config` opens your settings and `jarvisctl defaults` shows everything you can set. Add only what you want to change. For example:

```json
{
  "thermal": {"hot_c": 80},
  "protected": ["com.mybank.app"]
}
```

Add these to what is already in the file. Changes apply within a minute.

Other commands: `jarvisctl start | stop | restart | events | logs`.

## Safety limits

- The Android system, Magisk, KernelSU, ReSukiSU, APatch, Termux and everything running in it, Google Play services, the Arc Reactor launcher, the OpenJarvis apps, and your current home screen and keyboard can't be stopped or frozen. Settings can add to this list but not remove from it.
- Processes owned by the Android system can't be killed.
- If another app takes the tool server's port, the keeper tells you and doesn't start OpenJarvis, which would send that app the token. Running the installer again picks a new port and token.
- App and permission names are checked before they reach a command, and screenshots can only be saved under `/sdcard`.
- `root_shell` refuses to run unless you set `"allow_root_shell": true`. Its blocked-words list catches accidents. It does not make the tool safe.

These limits guard against mistakes by the AI. They don't contain software that already runs in Termux: once you give Termux full root, anything in Termux can use root. That includes OpenJarvis itself if you turn on its own shell tool.

The AI can still reboot the phone, turn off Wi-Fi, or freeze an ordinary app. To hide a tool, add `"exclude_tools": ["power"]` to the `jarvis-root` server entry in OpenJarvis's servers file. Reinstalling resets that entry.

## Tests

From this folder, with Python 3.11 or newer:

```
python -m unittest discover -s tests -t .
```

### What was tested

- Every safety limit above, the sentinel rules and the keeper, using made-up phone output.
- `install.sh` and `uninstall.sh` from start to finish in a temporary folder, with a stand-in for `su`. Starting the background programs was skipped.
- Loading and calling the tools with OpenJarvis's own code (commit `7a012dd`, 22 December 2026), over both connection types. This was a manual check and is not in the test suite.

### What was not tested

The tools and sentinel have not run on a real phone. The parts most likely to need adjusting are:

- **Android commands.** Phone makers and Android versions differ, especially for `toggle`, `notify`, `speak`, `cpu_governor` and temperature sensors.
- **Starting at boot**, through both the Magisk script and Termux:Boot.
- **Root details:** prompts, SELinux rules, and how each root app starts the boot script.
- **proot-distro:** starting OpenJarvis inside a real Linux environment. Folder layouts for versions 4 and 5 are handled, based on version 5's source code and the known layout of version 4.
- **Battery use** of the sentinel over a full day.

If something fails, `jarvisctl events` and `jarvisctl logs` show what happened.
