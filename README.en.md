<p align="center">
  <a href="README.md">简体中文</a> · <b>English</b>
</p>

# DSH Geek

DSH Geek is a **DSH (DeepSeek Harness) application built for Android**. It is not just an Android agent client — it can also be used directly as **Termux**, with a built-in terminal, Bash, Node, and the full Termux package ecosystem.

Current public mainline version: **0.1.1** (ARM64 · Android 10+).

[Download latest](https://github.com/1069982559/DSH-Geek/releases/latest) · [Adaptation status](ADAPTATION.md) · [Build from source](BUILDING.md)

## ⚠️ Read before installing: same package name as Termux

DSH Geek uses the Android package name **`com.termux`**, exactly the same as official Termux.

- **Cannot coexist with official Termux**: a device cannot install two apps with the same package name. If official Termux is installed, back up its files, repositories and sessions first, then uninstall it.
- **Takes over Termux's private directories**: DSH Geek uses `/data/data/com.termux` with `$PREFIX=/data/data/com.termux/files/usr` and `$HOME=/data/data/com.termux/files/home`, and ships the Termux bootstrap, terminal emulator and official Termux package sources.
- **Independently signed**: DSH Geek is a community build, not an official Termux, DeepSeek Harness or DeepSeek release, and does not receive official Termux APK updates.
- If an older DSH Geek build with a different signature is installed, uninstall it first; uninstalling clears app data, so back up first.

### Why use the `com.termux` package name?

Android isolates application data and permissions by package name. Termux paths, bootstrap, APT repositories, prebuilt binaries and many scripts all assume the `com.termux` identity and `/data/data/com.termux/files/...` locations.

With another package name, the project would have to maintain a separate Linux environment through PRoot or a VM, or lose compatibility with many Termux packages, binaries and scripts. DSH Geek runs DSH directly with **native Android Bionic + Node**, without PRoot, a VM or a second rootfs. Reusing `com.termux` lets it take over and reuse the complete Termux prefix, terminal and package sources, so familiar `pkg`/`apt`, `$PREFIX/bin/bash` and `~/storage` keep working.

The trade-off is that DSH Geek must own this package name exclusively, so the warning to back up and uninstall official Termux before installing is placed at the top of this README.

## What it is

### A complete DSH application

- The backend is **`dsh-termux`**, the Termux/Android distribution of the official DSH engine (based on `@deepseek-ai/dsh` 0.3.0-rc.2).
- Native Flutter UI covering chat, sessions, workspaces, files, terminals, model providers, skills, subagents, automation, plugins and settings.
- Tool approval, a workspace-write sandbox, phone storage mapping, the official DSH Web UI and Termux OpenSSH remote hosts.
- Runs directly inside a private Termux prefix with **no PRoot, VM or Linux compatibility layer**.

### Also usable as Termux

- Real Termux terminal emulator, PTY and Bash.
- Standard Termux `$PREFIX` / `$HOME` layout and `pkg`/`apt` package sources.
- First launch provisions the Termux bootstrap, Node 24 and common tools: Git, Python, ripgrep, jq, tmux, OpenSSH, curl, unzip and more.
- After granting storage permission, shared storage is exposed through `~/storage/shared`, `~/storage/downloads`, etc.
- You can run Node, npm/pnpm, shell scripts and the DSH CLI directly in the terminal; Termux sessions also appear in the app under a dedicated section.

## DSH architecture

DSH is a layered agent platform: clients connect to the engine over HTTP + WebSocket; the Cordis-based engine owns sessions, workspaces, tools, model routing, approvals and the official Web UI; tools and terminals execute in the host runtime. DSH Geek runs `dsh-termux` directly on a private Termux prefix with Bionic Node — no PRoot, VM or compatibility layer.

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/architecture-en-dark.svg">
    <img src="docs/architecture-en-light.svg" alt="DSH Geek architecture: Flutter UI and Kotlin host inside the Android app, connecting over loopback and NativeRPC to the DSH engine inside the Termux prefix" width="100%">
  </picture>
</p>

- **Engine**: official `@deepseek-ai/dsh` implements the agent loop, session persistence (JSONL), workspaces, model routing, tools, approvals and plugin lifecycle on Cordis services.
- **Protocol**: Flutter uses the pure-Dart `dsh_client` over local loopback HTTP/WebSocket; the same protocol connects to SSH remote hosts. The official Web UI is served by the engine's `host-webserver` / `web-app`.
- **Plugins**: model providers, tools, media, UI extensions, skills and subagents are mounted as Cordis plugins/bundles; DSH Geek adds only host-integration adaptations (`@dsh-geek/native-rpc` and the abwrap sandbox).
- **Single-APK host**: Flutter renders the UI; Kotlin handles Android lifecycle, Termux prefix provisioning, PTYs, storage mapping and installers. The engine runs as the app UID directly on Node inside the Termux prefix; tools and Bash stay inside the workspace boundary by default and need approval to escape it; after storage permission is granted, shared storage is exposed through `~/storage` symlinks.

## Performance and resource usage

Building on the DSH Go frontend and engineering baseline, DSH Geek systematically optimizes Android background residency, wake locks, rendering, package size and startup. **Compared with the DSH Go baseline, DSH Geek keeps lighter background residency and lower memory usage**: hidden features no longer wake background processes, idle wake locks are released on demand, and the UI stops unnecessary high-refresh and off-screen work.

| Metric (test1, Android 15 arm64) | DSH Go / previous baseline | DSH Geek current |
|---|---:|---:|
| Background processes | 3 (including hidden reminder process) | **2 (app + Node only)** |
| Total PSS after 120 s in background | 496.7 MiB | **417.0 MiB (-16%)** |
| App PSS | 317.6 MiB | **237.5 MiB (-80.1 MiB)** |
| Installed APK | 384.2 MiB | **267.9 MiB (-30%)** |
| Engine distribution tarball | 101.3 MiB | **99.1 MiB** |
| Idle CPU (60 s sample) | Early 0.1.0: about 15.8% of one core | **About 0.7–1.1% of one core** |
| Engine cold start to first RPC | Old build: port listening at 17.123 s (including a fixed 4 s wait) | **About 8.1–8.3 s** |

> Note: PSS, CPU, package size and cold-start figures are before/after measurements on test1, summed by UID; no comparable public Go sampling of full DSH process memory/load is available, so Go's specific values are not inferred here. Standalone Node startup reference: Geek 276 ms vs Go 93 ms (Go without snapshot: 106 ms). DSH Geek focuses on lowering background residency, memory and overall device load.

## Download and install

- Current version: **0.1.1**
- Platform: **Android 10+ (API 29+)**, **arm64-v8a**
- Release assets: `dsh-geek-0.1.1-arm64.apk`, `SHA256SUMS`, `update.json`
- Internet access is required on first launch to provision the Termux packages and runtime.
- Again: **back up and uninstall official Termux before installing**; DSH Geek and official Termux cannot coexist.

See [ADAPTATION.md](ADAPTATION.md) for adaptation coverage, closed items, remaining gaps and acceptance status.

## References and credits

- **Official DSH**: [`deepseek-ai/deepseek-harness`](https://github.com/deepseek-ai/deepseek-harness) — official DSH engine, protocol and plugin baseline (`@deepseek-ai/dsh` 0.3.0-rc.2).
- **dsh-termux**: [`1069982559/dsh-termux`](https://github.com/1069982559/dsh-termux) — Termux/Android distribution of the DSH engine.
- **Termux**: [`termux/termux-app`](https://github.com/termux/termux-app) — terminal emulator, bootstrap and package ecosystem.
- **DSH Go**: [`ccch1mneyyy/dsh-Go`](https://github.com/ccch1mneyyy/dsh-Go) — the original community Android DSH frontend and engineering base on which DSH Geek's frontend and early implementation were built.

Finally, special thanks to the **DSH Go** project and its contributors. DSH Geek would not exist without the foundation laid by DSH Go.

DSH Geek is a community project and is not affiliated with DeepSeek, the Termux team or the DSH Go upstream.
