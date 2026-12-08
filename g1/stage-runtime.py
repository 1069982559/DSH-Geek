"""Stage the installed Termux arm64 DSH runtime in an empty APK lib directory.

Requires llvm-readelf and patchelf (set PATCHELF to use a private binary).
"""

import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile


SYSTEM = {"libc.so", "libdl.so", "libm.so", "liblog.so", "libandroid.so"}


def dynamic(path):
    info = subprocess.check_output(["llvm-readelf", "-h", "-d", path], text=True)
    if not re.search(r"Machine:\s+AArch64\b", info) or "Dynamic section at" not in info:
        raise ValueError(f"not a dynamic AArch64 ELF: {path}")
    return re.findall(r"\((NEEDED|SONAME|RPATH|RUNPATH)\)[^\n]*?\[([^\]]*)\]", info)


def stage(output):
    output = output.resolve(strict=True)
    if any(output.iterdir()):
        raise ValueError(f"output directory must be empty: {output}")
    prefix = Path(os.environ["PREFIX"])
    lib = prefix / "lib"
    modules = lib / "dsh-termux/node_modules"
    sources = {
        "libdshnode.so": prefix / "bin/node",
        "libdshbash.so": prefix / "bin/bash",
        "libdshbuiltin.so": modules / "node-addon-require-builtin/build/napi/"
                                      "napi-v9-android-arm64/require_builtin.node",
        "libdshflock.so": modules / "@deepseek-ai/node-addon-system-android-arm64/bin/system.node",
    }
    patchelf = os.environ.get("PATCHELF") or shutil.which("patchelf") or prefix / "glibc/bin/patchelf"
    if not shutil.which(patchelf):
        raise ValueError("patchelf not found; set PATCHELF to its executable path")

    # Publish only after all copies have passed ELF and loader checks.
    with tempfile.TemporaryDirectory(dir=output) as tmp:
        work = Path(tmp)
        pending = list(sources)
        while pending:
            name = pending.pop()
            dst = work / name
            shutil.copyfile(sources[name], dst)
            dst.chmod(0o755)
            tags = dynamic(dst)
            args = []
            if any(tag in {"RUNPATH", "RPATH"} for tag, _ in tags):
                args.append("--remove-rpath")
            if ("SONAME", name) not in tags:
                args.extend(["--set-soname", name])
            expected = []
            for tag, dep in tags:
                if tag != "NEEDED":
                    continue
                target = dep
                if dep not in SYSTEM:
                    match = re.fullmatch(r"(lib[\w.+-]+)\.so((?:\.\d+)*)", dep, re.ASCII)
                    if not match:
                        raise ValueError(f"{name}: unsupported dependency {dep!r}")
                    target = "".join(match.groups()) + ".so"
                    src = (lib / dep).resolve(strict=True)
                    if target not in sources:
                        sources[target] = src
                        pending.append(target)
                    elif not sources[target].samefile(src):
                        raise ValueError(f"{name}: conflicting sources for {target}")
                    if target != dep:
                        args.extend(["--replace-needed", dep, target])
                expected.append(target)
            if args:
                subprocess.run([patchelf, *args, dst], check=True)
            wanted = [("SONAME", name)] + [("NEEDED", dep) for dep in expected]
            if sorted(dynamic(dst)) != sorted(wanted):
                raise ValueError(f"unexpected dynamic tags after patching {name}")

        subprocess.run([work / "libdshnode.so", "-e",
                        "for (const n of ['builtin','flock']) "
                        "process.dlopen({exports:{}}, './libdsh'+n+'.so'); "
                        "console.log(process.version)"],
                       cwd=work, env={"LD_LIBRARY_PATH": str(work)}, check=True)
        for name in sources:
            (work / name).rename(output / name)
    print(f"Staged {len(sources)} verified ELF files in {output}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, metavar="OUTPUT_LIB_DIR")
    try:
        stage(parser.parse_args().output)
    except (OSError, ValueError, KeyError, subprocess.CalledProcessError) as exc:
        sys.exit(f"stage-runtime: {exc}")
