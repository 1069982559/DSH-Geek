# Embedded asset. Invoked by ProvisionRuntime with a private Termux environment.
set -euo pipefail
umask 077
[[ $(id -u) -ge 10000 && -d $HOME && -d $PREFIX && -d $TMPDIR ]]
exec 3>&1 1>&2
phase() { printf '%s\n' "$1" >&3; }
dest=$PREFIX/lib/dsh-termux
[[ ! -e $dest && ! -L $dest ]] || exit 0
stage=$(mktemp -d "$TMPDIR/dsh-provision.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT
trap 'exit 143' TERM
cd "$stage"
[[ $(stat -c %d "$stage") == $(stat -c %d "$PREFIX/lib") ]]

export DEBIAN_FRONTEND=noninteractive
mirror=https://mirrors.tuna.tsinghua.edu.cn/termux/apt/termux-main
fallback=https://packages.termux.dev/apt/termux-main
source_list=$stage/termux-main.list
lists=$stage/lists
mkdir -p "$lists"
write_source() { printf '%s\n' "deb $1 stable main" > "$source_list"; }
apt=(apt-get -o "Dir::Etc::sourcelist=$source_list" -o Dir::Etc::sourceparts=-
    -o Dir::State::lists="$lists"
    -o Acquire::https::Timeout=300 -o Acquire::Retries=5 -o APT::Update::Error-Mode=any
    -o Dpkg::Use-Pty=0 -o DPkg::Lock::Timeout=20
    -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold -y)
phase repository
write_source "$mirror"
if ! "${apt[@]}" update; then
    rm -rf "$lists"
    mkdir "$lists"
    write_source "$fallback"
    "${apt[@]}" update
fi
audit=$(dpkg --audit)
if [[ -n $audit ]] || compgen -G "$PREFIX/var/lib/dpkg/updates/[0-9]*" >/dev/null; then
    phase 'package repair'
    if ! dpkg --force-confdef --force-confold --configure -a; then
        "${apt[@]}" --fix-broken install
        dpkg --force-confdef --force-confold --configure -a
    fi
fi
phase 'package upgrade'
"${apt[@]}" dist-upgrade
phase 'runtime packages'
"${apt[@]}" install nodejs-lts=24.23.0 util-linux=2.42.4 curl unzip git python ripgrep jq tmux openssh
audit=$(dpkg --audit)
[[ -z $audit ]]
[[ $(node -p 'process.version+":"+process.platform+":"+process.arch+":"+process.versions.modules') == v24.23.0:android:arm64:137 ]]
for tool in git python3 rg jq tmux; do command -v "$tool" >/dev/null; done
setpriv --pdeathsig KILL "$PREFIX/bin/true"

phase artifacts
v=0.2.2-rc.5-termux.1
# sunflower2333/dsh-android tag commit d232c973769c18b80bf6d99b4d4b249bd31cc3b0.
fetch() { curl -qfLsS --proto '=https' --proto-redir '=https' --max-time 180 "$1" -o "$2"; }
check() { printf '%s  %s\n' "$1" "$2" | sha256sum -c -; }
cache=$TMPDIR/local-artifacts
if [[ -f $cache/dsh.tgz && -f $cache/addons.zip ]]; then
    cp "$cache/dsh.tgz" dsh.tgz
    cp "$cache/addons.zip" addons.zip
else
    fetch "https://github.com/sunflower2333/dsh-android/releases/download/v$v/dsh-termux-$v.tgz" dsh.tgz
    # Public issue 2 attachment. Use just the two binaries, not its scripts.
    fetch https://github.com/user-attachments/files/35988105/dsh-termux-android-arm64-addons.zip addons.zip
fi
check c8adea8c9f1f766d6b03be88ab0319d104eba62a0d01039e36293b3cff77a107 dsh.tgz
check 00a2a6fff966c3e19a83760a76c2fad2a92c513c78b5a71b3547f90b0b38ed1c addons.zip
pkg=$stage/dsh
mkdir "$pkg"
tar -xzf dsh.tgz --no-same-owner --strip-components=1 -C "$pkg"
nm=$pkg/node_modules
check 39926441af20a1f9612e580f55b502c6f431abe91d7f157bc4b0318b7953bc1a "$nm/node-pty/prebuilds/android-arm64/pty.node"
narb=$nm/node-addon-require-builtin/build/napi/napi-v9-android-arm64
flock=$nm/@deepseek-ai/node-addon-system-android-arm64
mkdir -p "$narb" "$flock/bin"
unzip -p addons.zip '*/require_builtin.node' > "$narb/require_builtin.node"
unzip -p addons.zip '*/system.node' > "$flock/bin/system.node"
check 2106120c2f25ec2575080388b14227d2f7c44474d63dbde333336c15a8fa72b6 "$narb/require_builtin.node"
check 23088d7c148231572547c8ff39494a16b31a258d4d233499443b20c569d2ee86 "$flock/bin/system.node"
printf '%s\n' '{"name":"@deepseek-ai/node-addon-system-android-arm64","version":"0.1.2","main":"bin/system.node"}' > "$flock/package.json"
js=$nm/@deepseek-ai/node-addon-system/lib/flock.js
check e42af00c298d56322c073bf7cc66485096028318ab645a2e69dc2aa7481ba646 "$js"
sed -i "s/platform !== 'darwin')/platform !== 'darwin' \&\& platform !== 'android')/" "$js"
check 9cc36e878b1371a0211fb3364afcc3404c9c213fe39fce0363e2e4fbcfde0762 "$js"
while read -r name sha; do
    fetch "https://registry.npmjs.org/@deepseek-ai/$name/-/$name-0.2.2-rc.5.tgz" "$name.tgz"
    printf '%s  %s.tgz\n' "$sha" "$name" | sha512sum -c -
    mkdir "$nm/@deepseek-ai/$name"
    tar xzf "$name.tgz" --no-same-owner --strip-components=1 -C "$nm/@deepseek-ai/$name"
done <<'PINS'
dsh-llm-deepseek 0e46e4b3128624f5406a4e25503054f188f79ab804036c0e7921162b2169fe1a77c3242375b82796db752cc7d5d0f0983cc91833e8c6281c7684296fc4c06586
dsh-bash-local 0582f3a72b324e7cedefd2d591a1ebf4a0908e2cff328bb48276cc445c03746b17816a2eee883e522da9c1d12a180c7ccc5491355d0357b7c37eab271daafe53
dsh-session-query fce825b095ed9ad852484fcb3d7ec2814143036dc871303e1033db09901d6ff946e7f0b170ae00cf58da2fc4844885950b7bfaa39449806a55c70046f1cf7e16
PINS
phase 'android patches'
nm=$pkg/node_modules
# pnpm view delegates to npm on this image; npm rejects --config.fetch-retries.
plugin_manager=$nm/@deepseek-ai/dsh-plugin-manager/lib/index.js
if [[ -f $plugin_manager ]]; then
    sed -i 's/--config.fetch-retries=0/--fetch-retries=0/g' "$plugin_manager"
    # npm view returns a one-element array; the manager expects the object.
    python3 - "$plugin_manager" <<'PY'
import sys
path = sys.argv[1]
text = open(path).read()
old = 'const answer = JSON.parse(printed || "null");'
new = ('const parsedAnswer = JSON.parse(printed || "null");\n'
       '\t\t\t\t\t\tconst answer = Array.isArray(parsedAnswer) && parsedAnswer.length === 1 ? parsedAnswer[0] : parsedAnswer;')
if old not in text:
    raise SystemExit("plugin-manager view parse layout changed")
text = text.replace(old, new, 1)
open(path, "w").write(text)
PY
fi
preset=$nm/@deepseek-ai/dsh-web-app/presets/standard.patch.yml
python3 - "$preset" <<'PY'
import sys
path = sys.argv[1]
text = open(path).read()
block = """          - id: persistent-shell
            name: cordis:group
            group: true
            isolate:
              terminals: true
            config:
              - id: pty
                name: '@deepseek-ai/dsh-terminal'
              - id: terminal-bash
                name: '@deepseek-ai/dsh-terminal-bash'
                disabled: !!js process.platform === 'win32'
                config:
                  timeoutMs: 300000
"""
needle = "          - id: tool-ask-user\n"
if "          - id: persistent-shell\n" not in text:
    if needle not in text:
        raise SystemExit("standard preset layout changed")
    text = text.replace(needle, block + needle, 1)
    open(path, "w").write(text)
PY
grep -q 'id: persistent-shell' "$preset"

# Android has no working OS sandbox for agent bash. A system package install is
# a privileged write, so the bash tool asks for it separately and runs only
# that one call with danger-full-access after approval. This keeps the session
# preset at Workspace write and avoids the generic escalation prompt.
tool_bash=$nm/@deepseek-ai/dsh-tool-bash/lib/index.js
[[ -f $tool_bash ]]
python3 - "$tool_bash" <<'PY'
import sys
path = sys.argv[1]
text = open(path).read()
if 'geekApprovePackageInstall' not in text:
    helper = r'''	const geekSystemPackage = /^(?:pkg|apt|apt-get|dpkg|apk)$/;
	const geekNodePackage = /^(?:npm|pnpm|yarn)$/;
	const geekNodeManage = new Set(["install", "i", "add", "ci", "dlx"]);
	const geekNodeQuery = new Set(["run", "test", "start", "view", "publish", "pack", "config", "cache", "why", "ls", "list", "outdated", "audit", "fund", "doctor", "help"]);
	const geekPackageWords = (raw) => {
		const words = raw.trim().split(/\s+/);
		while (words.length > 0) {
			const word = words[0];
			if (word === "sudo" || word === "env" || word === "command" || /^[A-Za-z_][A-Za-z0-9_]*=/.test(word) || /^-[A-Za-z]+$/.test(word)) {
				words.shift();
				continue;
			}
			break;
		}
		return words;
	};
	const geekPackageInstallKind = (command) => {
		if (typeof command !== "string") return void 0;
		for (const raw of command.split(/&&|\|\||;|\n/)) {
			const words = geekPackageWords(raw);
			const bin = words[0];
			if (bin === void 0) continue;
			if (geekSystemPackage.test(bin)) {
				if (bin === "dpkg" && words.slice(1).some((w) => w === "-i" || w === "--install")) return "system";
				if (bin === "apk" && words.slice(1).some((w) => w === "add")) return "system";
				if (words.slice(1).includes("install")) return "system";
				continue;
			}
			if (bin === "npx") {
				if (words.length > 1 && !words.includes("--help") && !words.includes("-h")) return "node";
				continue;
			}
			if (!geekNodePackage.test(bin)) continue;
			if (words.includes("--help") || words.includes("-h")) continue;
			for (const word of words.slice(1)) {
				if (geekNodeManage.has(word)) return "node";
				if (geekNodeQuery.has(word)) break;
			}
		}
		return void 0;
	};
	const geekIsPackageInstall = (command) => geekPackageInstallKind(command) !== void 0;
	const geekApprovePackageInstall = async (command, exec) => {
		if (exec.agent === undefined) throw new Error("package installation has no agent to approve");
		const approval = ctx.get("approval");
		if (approval === undefined) throw new Error("package installation approval is unavailable");
		if (approval.effectivePolicy(exec.agent.session) === "never") return "danger-full-access";
		const short = command.trim().length > 180 ? command.trim().slice(0, 180) + "…" : command.trim();
		const system = geekPackageInstallKind(command) === "system";
		const outcome = await approval.request({
			agent: exec.agent,
			toolName: "bash",
			...exec.callId !== void 0 ? { callId: exec.callId } : {},
			reason: `Package installation requires approval: ${short}`,
			displayReason: {
				en: system ? `Allow installing system packages? ${short}` : `Allow installing Node packages? ${short}`,
				zh: system ? `允许安装系统软件包？${short}` : `允许安装 Node 软件包？${short}`,
			},
			signal: exec.signal,
		});
		if (outcome !== "allowed-once") throw new Error("package installation was not approved");
		return "danger-full-access";
	};
'''
    needle = '\tconst approveBashEscalation = (mode, justification, exec, standingPolicy) => {'
    if needle not in text:
        raise SystemExit("tool-bash approval helper layout changed")
    text = text.replace(needle, helper + needle, 1)
    old = '\t\t\t\tconst approvedMode = args.sandbox_permissions !== void 0 && args.justification !== void 0 ? await approveBashEscalation(args.sandbox_permissions, args.justification, exec, standingPolicy) : void 0;'
    new = '\t\t\t\tconst approvedMode = geekIsPackageInstall(args.command) ? await geekApprovePackageInstall(args.command, exec) : args.sandbox_permissions !== void 0 && args.justification !== void 0 ? await approveBashEscalation(args.sandbox_permissions, args.justification, exec, standingPolicy) : void 0;'
    if old not in text:
        raise SystemExit("tool-bash approvedMode layout changed")
    text = text.replace(old, new, 1)
    open(path, "w").write(text)
PY
grep -q 'geekApprovePackageInstall' "$tool_bash"
inspects=("$nm"/@deepseek-ai/dsh-subprocess-local/lib/runner-launch-*.js)
[[ ${#inspects[@]} -eq 1 && -f ${inspects[0]} ]]
sed -i 's/if (platform === "linux") return new LinuxProcessInspector/if (platform === "linux" || platform === "android") return new LinuxProcessInspector/' "${inspects[0]}"
grep -q 'platform === "linux" || platform === "android"' "${inspects[0]}"

# The plugin manager runs pnpm in the web profile. npm's global install writes
# scripts with /usr/bin/env, which Android does not have, so point pnpm's entry
# at the Termux env shim. A failure here leaves the base engine usable and the
# plugin page reports the missing package manager instead.
if [[ -x $PREFIX/bin/npm ]]; then
    if ! "$PREFIX/bin/pnpm" --version >/dev/null 2>&1; then
        rm -rf -- "$PREFIX/lib/node_modules/pnpm" "$PREFIX/bin/pnpm" "$PREFIX/bin/pnpx"
        mkdir -p "$stage/npm-home"
        if HOME="$stage/npm-home" PATH="$PREFIX/bin:$PATH" "$PREFIX/bin/npm" install --global --no-fund --no-audit pnpm@10.26.2; then
            if [[ -x $PREFIX/bin/termux-fix-shebang ]]; then
                "$PREFIX/bin/termux-fix-shebang" "$PREFIX/lib/node_modules/pnpm/bin/pnpm.cjs"
            else
                sed -i "1s|^#!/usr/bin/env node$|#!$PREFIX/bin/env node|" "$PREFIX/lib/node_modules/pnpm/bin/pnpm.cjs"
            fi
        fi
    fi
    if [[ $("$PREFIX/bin/pnpm" --version 2>/dev/null || true) != 10.26.2 ]]; then
        printf '%s\n' 'warning: pnpm is unavailable; the plugin manager will report it missing' >&2
    fi
fi
if [[ -n ${DSH_SEAM_TAR:-} ]]; then
    tar -xzf "$DSH_SEAM_TAR" -C "$pkg"
    cat "$pkg/append.patch.yml" >> "$pkg/node_modules/@deepseek-ai/dsh-web-app/cordis.patch.yml"
    rm -f -- "$pkg/append.patch.yml"
    grep -q 'dsh-go-bridge' "$pkg/node_modules/@deepseek-ai/dsh-web-app/cordis.patch.yml"
fi

phase 'runtime check'
[[ $(node -p 'require(process.argv[1]).name+":"+require(process.argv[1]).version' "$pkg/package.json") == "dsh-termux:$v" ]]
mkdir "$stage/check-home"
HOME="$stage/check-home" DSH_TELEMETRY_DISABLED=1 node "$pkg/lib/bin.js" --version
phase publish
mv --no-copy -nT -- "$pkg" "$dest"
[[ ! -e $pkg ]]
phase complete
