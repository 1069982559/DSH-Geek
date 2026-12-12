# @dsh-go/phone-control

An Android-control MCP server packaged as a DSH bundle plugin. The plugin
registers a local stdio MCP server through `ctx.mcpManager`; disabling or
uninstalling the plugin unmounts the server and withdraws every `phone_*` tool.

## Tools

- `phone_info` — model, Android version, screen geometry, root/ADB availability.
- `phone_screenshot` — PNG capture, optional image content.
- `phone_ui_dump` — compact accessibility tree with text, ids, bounds, tap centers.
- `phone_tap`, `phone_swipe`, `phone_key`, `phone_text`.
- `phone_open_app`, `phone_foreground`.
- `phone_adb_status`, `phone_adb_pair`, `phone_adb_connect`,
  `phone_adb_disconnect`, `phone_adb_discover`.

With root (`su`) the server uses `screencap`, `uiautomator`, `input`, `am`,
`wm`, `dumpsys`, `cmd` and `settings`. Without root, wireless ADB is the
privileged fallback: the server prefers a connected ADB device, then root, then
direct Termux commands. UI capture and injection without either fail with an
explicit error. Non-ASCII `phone_text` requires ADBKeyboard
(`com.android.adbkeyboard`).

## Wireless ADB (non-root, Developer options)

1. In Termux: `pkg install android-tools`.
2. Android Settings → Developer options → Wireless debugging, then
   “Pair device with pairing code”. Note the pairing port and six-digit code.
3. Call `phone_adb_pair` with that port and code.
4. Use the separate connect port shown on the Wireless debugging screen with
   `phone_adb_connect` (host `127.0.0.1`). Pairing and connect ports differ.
5. `phone_adb_status` should show the selected device. The normal tools then
   use ADB automatically. `phone_adb_discover` may work on adb builds with
   mDNS; otherwise read both ports from the developer screen.

## Install

From this directory:

```sh
npm pack
```

Then use DSH Web → Plugins → import the generated `.tgz`, or from the Termux
engine:

```sh
dsh plugin --profile web add file:/absolute/path/to/dsh-go-phone-control-0.2.0.tgz
```

Restart the engine if HMR reports that a restart is required. The plugin appears
as `phone-control`; disabling it stops the MCP child process.

## Security

`su` is powerful. Do not add a raw shell tool to a production phone. This
package only exposes typed UI actions, and the MCP server is a separate process
with its own temporary screenshot/UI-dump directory. Grant root only to the
Termux/DSH app, and review each action the model proposes. Secure/DRM windows
may produce black screenshots.
