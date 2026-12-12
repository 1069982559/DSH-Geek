# @dsh-go/phone-control

An Android-control MCP server packaged as a DSH bundle plugin. The plugin
registers a local stdio MCP server through `ctx.mcpManager`; disabling or
uninstalling the plugin unmounts the server and withdraws every `phone_*` tool.

## Tools

- `phone_info` — model, Android version, screen geometry, root availability.
- `phone_screenshot` — PNG capture, optional image content.
- `phone_ui_dump` — compact accessibility tree with text, ids, bounds, tap centers.
- `phone_tap`, `phone_swipe`, `phone_key`, `phone_text`.
- `phone_open_app`, `phone_foreground`.

With root (`su`) the server uses `screencap`, `uiautomator`, `input`, `am`,
`wm`, `dumpsys`, `cmd` and `settings`. Without root, `phone_info`, `am start`
and a few Termux-visible commands may still work; UI capture and injection
fail with an explicit root error. Non-ASCII `phone_text` requires ADBKeyboard
(`com.android.adbkeyboard`).

## Install

From this directory:

```sh
npm pack
```

Then use DSH Web → Plugins → import the generated `.tgz`, or from the Termux
engine:

```sh
dsh plugin --profile web add file:/absolute/path/to/dsh-go-phone-control-0.1.1.tgz
```

Restart the engine if HMR reports that a restart is required. The plugin appears
as `phone-control`; disabling it stops the MCP child process.

## Security

`su` is powerful. Do not add a raw shell tool to a production phone. This
package only exposes typed UI actions, and the MCP server is a separate process
with its own temporary screenshot/UI-dump directory. Grant root only to the
Termux/DSH app, and review each action the model proposes. Secure/DRM windows
may produce black screenshots.
