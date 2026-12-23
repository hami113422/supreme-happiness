# Phone coding setup (Termux)

One script that sets up coding on an Android phone. It runs entirely on the phone: no PC, SSH, adb or pairing codes.

## Paste this

Open the **plain Termux app** (not Ubuntu, Kali or a root shell) and paste this one line:

```bash
curl -fsSL https://raw.githubusercontent.com/hami113422/supreme-happiness/HEAD/termux-setup/setup.sh -o ~/phone-setup.sh && bash ~/phone-setup.sh
```

The line works once this folder is on the repository's default branch. Allow about 6 GB of free storage, plus up to 5 GB if you want the offline model. Use Wi-Fi if you can, and keep Termux on screen.

It asks one question: whether to download the offline model. It ends with `ALL DONE`, or a list of what didn't work and why. Running the same line again is safe; it only redoes what's missing.

## What you get

| Command | What it does |
|---|---|
| `jcode myapp` | Claude Code in `~/projects/myapp`. The first time, it asks you to sign in with a paid Claude plan or a Console account. |
| `jcode myapp -p "add tests"` | One Claude Code task, then exit. Anything after the project name goes to `claude`. |
| `jcode-offline "question"` | One answer from a model on the phone. No internet or account. |
| `jcode-offline` | Chat with that model. |
| `jcode-offline --agent myapp "task"` | **Experimental and very slow.** The model edits files in `~/projects/myapp` itself. |

In Termux itself:

- **Tools:** git, GitHub CLI, Python, Node.js, make, neovim, tmux, ripgrep, fd, jq, htop, shellcheck
- **Compilers:** C/C++, Rust, Go, Java 21

Claude Code doesn't list Termux as a supported system, so it runs in an Ubuntu environment inside Termux. An Ubuntu you already have under the name `ubuntu` is reused, not replaced.

### What to expect offline

Use `jcode-offline` for questions and short pieces of code that you paste in yourself. Speed varies a lot. On a Pixel 11 Pro with the 4B model, two questions took 51 seconds (including loading the model) and 2 minutes 45 seconds. Both answers were correct.

The agent is not a replacement for `jcode`. On the same phone it took 3 minutes 12 seconds to create a one-line `hello.py`, which was correct. That is the only task it has finished on a phone, so expect bigger ones to take much longer or fail. It can read and edit files but can't run commands.

## Options

Add these to the end of the line, for example `bash ~/phone-setup.sh --offline`.

| Option | Effect |
|---|---|
| `--offline` | Install the offline model without asking. It picks `qwen3.5:4b` (3.4 GB), `2b` or `0.8b` to fit the phone's memory. |
| `--offline=MODEL` | Use a different [Ollama model](https://ollama.com/library). It needs tool support. |
| `--no-offline` | Don't ask about the offline model. |
| `--minimal` | Skip the compilers. Needs about 3 GB. |
| `--skip-upgrade` | Don't upgrade existing Termux packages first. |
| `--yes` | Ask nothing. Leaves the offline model out unless you add `--offline`. |

## Safety

- It never installs or starts an SSH server, and never asks for or saves a password, key or pairing code. Claude Code keeps its own sign-in inside Ubuntu.
- It refuses to run as root.
- `jcode` starts Ubuntu without `/sdcard` or the rest of Termux's files; only `~/projects` is shared. This limits accidents. It isn't a security wall.
- `jcode` keeps Claude Code's normal permission questions on.
- `jcode-offline --agent` runs in Termux itself. It can't run commands, and it asks before touching files outside the project, but not before editing files inside it.
- The offline model server listens only on the phone (`127.0.0.1`, port 11436) and stops when you exit.
- If you already have your own `jcode` command, it is kept as a backup file.

## If something goes wrong

The full log is `~/phone-setup.log`.

- **`[Process completed (signal 9)]`:** Android killed Termux. Set Termux's battery use to Unrestricted. In Developer options, turn on "Disable child process restrictions" if your phone has it.
- **The offline model is killed or the phone slows to a crawl:** it ran out of memory. Close other apps and other local models, or use a smaller one: `bash ~/phone-setup.sh --offline=qwen3.5:2b`.
- **`curl` fails with a library error:** run `pkg upgrade`, then paste the line again.
- **Package mirror errors:** run `termux-change-repo` and choose another mirror.

## What has been tested

Tested on Linux (x86_64):

- The script and launchers in the real Termux shell environment (the `termux/termux-docker` image), with stand-ins for package installs, Ubuntu and the model: clean run, second run, no internet, a package failing for lack of storage, a failed download, and refusing to run in the wrong place.
- The Ubuntu and Claude Code part for real, with proot-distro 5.12: installed twice, then `jcode` started Claude Code 2.1.356 up to its sign-in message. The standard installer's download server was blocked there, so this used the script's backup, the npm registry.
- The offline part with the real Ollama 0.40.25 and OpenCode 2.6.7: the port, memory and thread limits took effect. Ollama ran a tiny dummy model, and the agent created a file using a stand-in model server.

Tested on a Pixel 11 Pro:

- `jcode`, with Claude Code signed in.
- The offline settings this script writes: two questions and one small agent task, with the times above. At least 3.8 GB of memory stayed available during the agent task. The phone was online for these.
- Offline chat with internet and the PC link blocked, using an earlier hand-tuned version of the settings. It answered correctly in 15 seconds.

**Not tested on the phone yet:** the current offline settings with the internet off, and any larger agent task.

To rerun the automated checks, with Docker: `termux-setup/tests/run.sh`
