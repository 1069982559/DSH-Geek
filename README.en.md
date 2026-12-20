<p align="center">
  <a href="README.md">简体中文</a> · <b>English</b>
</p>

# DSH Geek

DSH Geek is a **DSH (DeepSeek Harness) application built for Android**. It is not just an Android agent client — it can also be used directly as **Termux**, with a built-in terminal, Bash, Node, and the full Termux package ecosystem.

Current public mainline version: **0.1.8** (ARM64 · Android 10+).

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

The comparison below uses the same test1 (Android 15 arm64) and `/data/local/tmp/bench` scripts. DSH Go 2.0.0 and DSH Geek 0.1.1 are historical measurements (v73/v76); DSH Geek 0.1.2 was re-run on 2026-12-18 (v88, `dsh-termux 0.3.0-rc.2-termux.7`, Node 24.24.0; Go uses Node 24.22.3):

| Metric | DSH Go 2.0.0 (historical) | DSH Geek 0.1.1 (historical) | DSH Geek 0.1.2 (current) |
|---|---:|---:|---:|
| Resident processes while engine runs | 4 (app, reminder, engine Node, phone relay) | 2 (app, engine Node) | **2 (app, engine Node)** |
| Idle CPU (run-long 60 s window) | 2.01% of one core (1.91–2.11%) | 1.19% of one core (1.18–1.21%) | **0.032% of one core (2 ticks/61.9 s)** |
| Total PSS at end of run-long | 508.5 MiB (506.1–510.9) | 510.6 MiB (505.4–515.7) | **499.0 MiB (510,986 kB)** |
| run-stack 45 s total PSS | 652.8 MiB (3-run mean, 649.8–654.7) | 518.0 MiB (single) | **500.1 MiB (512,060 kB)** |
| Total PSS after 120 s in background (HOME) | 453.8 MiB (464,682 kB) | 417.0 MiB (427,006 kB) | **417.1 MiB (427,159 kB)** |
| 60 s background CPU after HOME | 0.65% of one core (39 ticks/60 s) | 1.07% of one core (64 ticks/60 s) | **0.033% of one core (2 ticks/60 s)** |
| Cold start to port ready (run-long) | 14.12 s (14.0–14.3, 2-run mean) | 17.59 s (16.8–18.4, 2-run mean) | **16.95 s (single)** |
| run-stack cold start to ready | 14.22 s (3-run mean: 13.96–14.55) | 16.52 s (single) | **16.22 s (single)** |
| run-stack tap to ready | 8.75 s (3-run mean: 8.47–9.10) | 11.21 s (single) | **10.83 s (single)** |
| Installed APK | 274.5 MiB (287,809,158 B) | 267.9 MiB (280,853,839 B, v73 measurement) | **200.7 MiB (210,476,367 B)** |
| Standalone Node startup median | 93 ms (10 reps) | 276 ms (10 reps) | **258 ms (15 reps)** |

DSH Geek 0.1.8 adds native rendering for official Cordis standard plugins: open Settings → Capabilities → Dafeiyu to render and use the React settings page natively, with QuickJS isolated in an Android `isolatedProcess` and automatic worker recovery; it also covers IME composition, focus/blur, keyboard types and `select`/`optgroup`, and shows the reason plus an official Web fallback for unsupported native UIs (such as the Xingxi canvas). Native coverage currently includes `settings.section`, `conversation.composer.dock`, `shell.overlay` and `conversation.hero.options`; images, inline chat cards and module style resources remain for a later release.

DSH Geek 0.1.7 moves to the official DSH 0.3.0-rc.4 engine (`dsh-termux 0.3.0-rc.4-termux.1`), aligns the slot catalog with rc.4 (152 official keys, including `app-cast.overlay`), matches dynamic Cordis plugins by `dyn/<pluginId>` and `<pluginId>.<packageId>` while honoring active occupancy, and updates island lookup, recipes and the ui.json schema.

DSH Geek 0.1.6 shows only plugins using the standard DSH protocol (not adapted to DSH Go native extensions); the `dshGo.adapted` marker in `dsh-go.json` filters them, and no DSH Go adaptation sections, risk, screenshot or other sidecar data is shown.

DSH Geek 0.1.4 fixes context usage ring decoding under the local native RPC (nested projection maps) and shortens the workspace-write composer permission pill to “Workspace” to avoid overflow.

DSH Geek 0.1.3 removes some upstream code: the companion room, light companion and tavern, along with their entry points, assets and dependencies, while keeping voice calls and read-aloud; below the composer, model selection is on the left, session permission in the center and the context usage ring on the right.

Compared with DSH Go 2.0.0, DSH Geek 0.1.2 has half the resident processes, about 98.4% lower foreground idle CPU, about 1.9% lower run-long total PSS, about 23.4% lower run-stack 45 s PSS, about 8.1% lower background PSS and about 95% lower background CPU, and a 26.9% smaller single APK. Cold start to port ready remains about 2.8 s slower (16.95 s vs 14.12 s), and standalone Node startup remains slower than Go (258 ms vs 93 ms) though improved from 276 ms on 0.1.1. Versus 0.1.1, 0.1.2 cuts foreground idle CPU from 1.19% to 0.032%; the APK is 25.1% smaller than the v73 measured package in the table and 47.7% smaller than the 0.1.1 public release package (402,812,309 B). Raw records: `archive/receipts/v73-geek-vs-go.txt`, `v76-b10-device.txt`, `v88-perf-table-0.1.2.txt`.

### Historical Node runtime benchmarks (v73; Geek 0.1.1 / Go 2.0.0)

0.1.2 still uses Node 24.24.0; these four low-level benchmarks were not re-run:

| Metric | DSH Go 2.0.0 | DSH Geek 0.1.1 |
|---|---:|---:|
| Node SHA-256 256 MiB wall | ~184–188 ms | ~184–188 ms |
| JS loop CPU | ~340–349 ms | ~341–391 ms |
| Node 256 MiB write | 305.8 MB/s | 274.4 MB/s |
| Node 256 MiB read | 623.1 MB/s | 621.8 MB/s |

## Download and install

- Current version: **0.1.8**
- Platform: **Android 10+ (API 29+)**, **arm64-v8a**
- Release assets: `dsh-geek-0.1.8-arm64.apk`, `SHA256SUMS`, `update.json`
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
