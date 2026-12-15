# abwrap

- Upstream: https://github.com/dukmu/abwrap-android
- Version: 3.0.4
- License: MIT (see `LICENSE` in this directory)
- Binary: `../../bin/abwrap` (ARM64 Android PIE, API 24, Bionic; SHA-256 `c540727cf7b1c9075e5433a9bbed60801553ef08a788477bb948dc410a02923c`)

Built from the pinned 3.0.4 source plus
`0001-preserve-inherited-cwd.patch` (preserve the inherited working directory
like bwrap when `--chdir` is absent, instead of always starting in `/`),
compiled with:

```sh
clang -O2 -Iinclude src/*.c -o abwrap
```

The binary is used only as the operator-supplied `runnerCommand` for the
official `@deepseek-ai/dsh-sandbox-local` provider in the `geek-native`
profile. It provides userspace filesystem enforcement for the bwrap-style
profile arguments DSH emits; full process/network/UID isolation is not claimed.
