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
printf '%s\n' 'deb https://packages.termux.dev/apt/termux-main stable main' > "$stage/termux-main.list"
apt=(apt-get -o "Dir::Etc::sourcelist=$stage/termux-main.list" -o Dir::Etc::sourceparts=-
    -o Acquire::https::Timeout=25 -o Acquire::Retries=2 -o APT::Update::Error-Mode=any
    -o Dpkg::Use-Pty=0 -o DPkg::Lock::Timeout=20
    -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold -y)
phase repository
"${apt[@]}" update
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
"${apt[@]}" install nodejs-lts=24.23.0 util-linux=2.42.4 curl unzip
audit=$(dpkg --audit)
[[ -z $audit ]]
[[ $(node -p 'process.version+":"+process.platform+":"+process.arch+":"+process.versions.modules') == v24.23.0:android:arm64:137 ]]
setpriv --pdeathsig KILL "$PREFIX/bin/true"

phase artifacts
v=0.2.2-rc.5-termux.1
# sunflower2333/dsh-android tag commit d232c973769c18b80bf6d99b4d4b249bd31cc3b0.
fetch() { curl -qfLsS --proto '=https' --proto-redir '=https' --max-time 180 "$1" -o "$2"; }
check() { printf '%s  %s\n' "$1" "$2" | sha256sum -c -; }
fetch "https://github.com/sunflower2333/dsh-android/releases/download/v$v/dsh-termux-$v.tgz" dsh.tgz
check c8adea8c9f1f766d6b03be88ab0319d104eba62a0d01039e36293b3cff77a107 dsh.tgz
# Public issue 2 attachment. Use just the two binaries, not its scripts.
fetch https://github.com/user-attachments/files/35988105/dsh-termux-android-arm64-addons.zip addons.zip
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
phase 'runtime check'
[[ $(node -p 'require(process.argv[1]).name+":"+require(process.argv[1]).version' "$pkg/package.json") == "dsh-termux:$v" ]]
mkdir "$stage/check-home"
HOME="$stage/check-home" DSH_TELEMETRY_DISABLED=1 node "$pkg/lib/bin.js" --version
phase publish
mv --no-copy -nT -- "$pkg" "$dest"
[[ ! -e $pkg ]]
phase complete
