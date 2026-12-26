#!/usr/bin/env python3
"""Package the independent Manager and Zygisk build outputs in out/."""

import argparse
import hashlib
import os
from pathlib import Path
import re
import stat
import subprocess
import zipfile


EXECUTABLES = {
    "post-fs-data.sh", "app_process", "prepare.sh", "action.sh", "customize.sh",
    "META-INF/com/google/android/update-binary",
}


def require_file(path):
    if not path.is_file() or path.stat().st_size == 0:
        raise ValueError(f"Missing or empty build output: {path}")


def apk_version(apk, aapt2):
    result = subprocess.run(
        [str(aapt2), "dump", "badging", str(apk)],
        check=True, capture_output=True, text=True,
    )
    header = next((line for line in result.stdout.splitlines() if line.startswith("package: ")), "")
    name = re.search(r" versionName='(.*?)'(?= \w+='|\s*$)", header)
    code = re.search(r" versionCode='([0-9]+)'", header)
    if not name or not name[1].strip() or not code:
        raise ValueError(f"Cannot read versionName and versionCode from {apk}")
    return name[1], code[1]


def verify_engine(module):
    expected = []
    for name in ("patcher.jar", "bootstrap.dex"):
        path = module / name
        require_file(path)
        expected.append(f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {name}")
    manifest = module / "engine.sha256"
    require_file(manifest)
    if manifest.read_text().splitlines() != expected:
        raise ValueError("Module engine files do not match engine.sha256")


def package(out, target, aapt2=None):
    apk = out / "manager.apk"
    if target != "zygisk":
        require_file(apk)
    if target == "manager":
        return apk

    module = out / "module"
    for name in sorted(EXECUTABLES | {"module.prop", "common.sh", "META-INF/com/google/android/updater-script"}):
        require_file(module / name)
    # Magisk uses the presence of this empty marker to disable automatic mounts.
    if not (module / "skip_mount").is_file():
        raise ValueError("Missing build output: skip_mount")
    verify_engine(module)
    properties = (module / "module.prop").read_text()
    if target == "all":
        if aapt2 is None:
            sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
            if not sdk:
                raise ValueError("Set ANDROID_HOME or supply --aapt2 to read the Manager APK version")
            aapt2 = Path(sdk) / "build-tools/37.0.0/aapt2"
        version, code = apk_version(apk, aapt2)
        properties, names = re.subn(r"^version=.*$", lambda _: f"version={version}", properties, flags=re.M)
        properties, codes = re.subn(r"^versionCode=.*$", lambda _: f"versionCode={code}", properties, flags=re.M)
        if names != 1 or codes != 1:
            raise ValueError("module.prop must contain one version and one versionCode")
    else:
        match = re.search(r"^version=(.+)$", properties, re.M)
        if not match:
            raise ValueError("module.prop has no version")
        version = match[1]

    file_version = re.sub(r'[\\/:*?"<>|\x00-\x1f\x7f]', "_", version)
    suffix = "-template" if target == "zygisk" else ""
    archive = out / f"WSPosed-v{file_version}{suffix}.zip"
    contents = {}
    for path in sorted(module.rglob("*")):
        if path.is_file():
            name = path.relative_to(module).as_posix()
            if name == "manager.apk":
                raise ValueError("Zygisk output must not contain a Manager APK")
            contents[name] = path.read_bytes()
    contents["module.prop"] = properties.encode()
    if target == "all":
        contents["manager.apk"] = apk.read_bytes()

    with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_DEFLATED) as output:
        for name, data in sorted(contents.items()):
            entry = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            entry.create_system = 3
            mode = 0o755 if name in EXECUTABLES else 0o644
            entry.external_attr = (stat.S_IFREG | mode) << 16
            entry.compress_type = zipfile.ZIP_DEFLATED
            output.writestr(entry, data)

    with zipfile.ZipFile(archive) as result:
        if result.testzip() is not None:
            raise ValueError(f"Corrupt module ZIP: {archive}")
        if target == "all" and result.read("manager.apk") != apk.read_bytes():
            raise ValueError("Packaged Manager APK differs from the build output")
    return archive


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=("all", "manager", "zygisk"), default="all")
    parser.add_argument("--out", type=Path, default=Path(__file__).resolve().parents[1] / "out")
    parser.add_argument("--aapt2", type=Path)
    args = parser.parse_args()
    try:
        result = package(args.out, args.target, args.aapt2)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Packaging failed: {error}\n")
    print(result)


if __name__ == "__main__":
    main()
