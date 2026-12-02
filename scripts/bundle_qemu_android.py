#!/usr/bin/env python3
"""
Fetches real ARM64 (aarch64) Android Bionic QEMU binaries + shared libraries
from Termux's official APT repository and EDK2 OVMF UEFI firmware, normalizes
ELF SONAME/DT_NEEDED/RPATH entries with patchelf so Android PackageManager
extracts every library cleanly into nativeLibraryDir, and places them into:
  - app/src/main/jniLibs/arm64-v8a/
  - app/src/main/assets/firmware/
"""

import argparse
import gzip
import hashlib
import io
import lzma
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

TERMUX_REPOS = [
    "https://packages.termux.dev/apt/termux-main",
    "https://grimler.se/termux/termux-main",
]
INDEX_SUFFIXES = [
    "dists/stable/main/binary-aarch64/Packages.xz",
    "dists/stable/main/binary-aarch64/Packages.gz",
    "dists/stable/main/binary-aarch64/Packages",
]

SEED_PACKAGES = [
    "qemu-system-x86-64-headless",
    "qemu-common",
    "qemu-utils",
]

# Base shells/utilities we do not want to pull unnecessarily
SKIP_PACKAGES = {
    "apt",
    "bash",
    "coreutils",
    "dash",
    "debianutils",
    "diffutils",
    "dpkg",
    "findutils",
    "gawk",
    "grep",
    "gzip",
    "ncurses-utils",
    "sed",
    "tar",
    "termux-tools",
    "util-linux",
}

# Libraries provided directly by Android OS (/system/lib64)
ANDROID_SYSTEM_LIBS = {
    "libc.so",
    "libm.so",
    "libdl.so",
    "liblog.so",
    "libandroid.so",
    "libOpenSLES.so",
    "libmediandk.so",
    "libvulkan.so",
    "libEGL.so",
    "libGLESv2.so",
    "libGLESv3.so",
    "libjnigraphics.so",
    "libaaudio.so",
    "libcamera2ndk.so",
    "libnativewindow.so",
    "libneuralnetworks.so",
    "libsync.so",
    "libstdc++.so",
}

NEEDED_RE = re.compile(r"\(NEEDED\)\s+Shared library:\s+\[([^\]]+)\]")
SONAME_RE = re.compile(r"\(SONAME\)\s+Library soname:\s+\[([^\]]+)\]")


def download_bytes(url: str) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": "Windroid11-Builder/1.0"})
    with urllib.request.urlopen(req, timeout=120) as resp:
        return resp.read()


def fetch_packages_index() -> tuple[str, dict[str, dict[str, str]]]:
    raw_text = None
    chosen_repo = TERMUX_REPOS[0]
    last_err = None
    for repo in TERMUX_REPOS:
        for suffix in INDEX_SUFFIXES:
            url = f"{repo}/{suffix}"
            try:
                print(f"Downloading Termux package index: {url}")
                data = download_bytes(url)
                if url.endswith(".xz"):
                    data = lzma.decompress(data)
                elif url.endswith(".gz"):
                    data = gzip.decompress(data)
                raw_text = data.decode("utf-8", errors="replace")
                chosen_repo = repo
                break
            except Exception as exc:
                last_err = exc
        if raw_text is not None:
            break
    if raw_text is None:
        raise RuntimeError(f"Failed to fetch Termux Packages index: {last_err}")

    packages: dict[str, dict[str, str]] = {}
    provides_map: dict[str, str] = {}

    for block in raw_text.strip().split("\n\n"):
        meta: dict[str, str] = {}
        current_key = None
        for line in block.splitlines():
            if line.startswith((" ", "\t")) and current_key:
                meta[current_key] += " " + line.strip()
            elif ":" in line:
                k, v = line.split(":", 1)
                current_key = k.strip()
                meta[current_key] = v.strip()
        pkg = meta.get("Package")
        if pkg:
            packages[pkg] = meta
            if "Provides" in meta:
                for p in meta["Provides"].split(","):
                    parts = p.strip().split()
                    if parts:
                        provides_map.setdefault(parts[0], pkg)

    for vname, provider in provides_map.items():
        if vname not in packages:
            packages[vname] = packages[provider]

    return chosen_repo, packages


def resolve_dependencies(packages: dict[str, dict[str, str]], seeds: list[str]) -> list[dict[str, str]]:
    visited: set[str] = set()
    queue = list(seeds)
    resolved: dict[str, dict[str, str]] = {}

    while queue:
        pkg_name = queue.pop(0)
        if pkg_name in visited or pkg_name in SKIP_PACKAGES:
            continue
        meta = packages.get(pkg_name)
        if not meta:
            print(f"Warning: package '{pkg_name}' not found in index, skipping")
            continue
        real_name = meta["Package"]
        if real_name in visited or real_name in SKIP_PACKAGES:
            continue
        visited.add(real_name)
        resolved[real_name] = meta

        depends_raw = ", ".join(filter(None, [meta.get("Pre-Depends", ""), meta.get("Depends", "")]))
        if not depends_raw:
            continue
        for group in depends_raw.split(","):
            chosen = None
            for alt in group.split("|"):
                candidate = alt.strip().split(" ", 1)[0].split(":", 1)[0]
                if candidate and candidate not in SKIP_PACKAGES and candidate in packages:
                    chosen = candidate
                    break
            if chosen and chosen not in visited:
                queue.append(chosen)

    return list(resolved.values())


def parse_elf_needed(path: Path) -> list[str]:
    out = subprocess.check_output(["readelf", "-d", str(path)], text=True, stderr=subprocess.DEVNULL)
    return NEEDED_RE.findall(out)


def map_android_soname(orig_name: str) -> str:
    if orig_name in ANDROID_SYSTEM_LIBS:
        return orig_name
    if orig_name.endswith(".so"):
        return orig_name
    if ".so." in orig_name:
        base, ver = orig_name.split(".so.", 1)
        safe_ver = re.sub(r"[^A-Za-z0-9_]", "_", ver)
        return f"{base}_{safe_ver}.so"
    return f"{orig_name}.so"


def is_elf_file(path: Path) -> bool:
    try:
        with open(path, "rb") as f:
            return f.read(4) == b"\x7fELF"
    except OSError:
        return False


def resolve_in_sysroot(path: Path, sysroot: Path) -> Path:
    current = path
    for _ in range(16):
        if current.is_symlink():
            target = Path(os.readlink(current))
            if target.is_absolute():
                current = sysroot / str(target).lstrip("/")
            else:
                current = current.parent / target
        else:
            break
    return current


def index_staged_libs(lib_root: Path, sysroot: Path) -> dict[str, Path]:
    lib_map: dict[str, Path] = {}
    for root, _, files in os.walk(lib_root):
        for fname in files:
            fpath = Path(root) / fname
            if ".so" in fname and (fpath.is_file() or fpath.is_symlink()):
                real = resolve_in_sysroot(fpath, sysroot)
                if real.exists() and real.is_file() and is_elf_file(real):
                    lib_map.setdefault(fname, real)
    return lib_map


def patch_elf(target: Path, needed_mapping: dict[str, str], soname: str | None) -> None:
    cmd = ["patchelf", "--set-rpath", "$ORIGIN"]
    if soname:
        cmd.extend(["--set-soname", soname])
    existing_needed = parse_elf_needed(target)
    for old_need in existing_needed:
        new_need = needed_mapping.get(old_need)
        if new_need and new_need != old_need:
            cmd.extend(["--replace-needed", old_need, new_need])
    cmd.append(str(target))
    subprocess.check_call(cmd)


def stage_firmware(share_qemu: Path, out_fw_dir: Path) -> None:
    out_fw_dir.mkdir(parents=True, exist_ok=True)

    # 1. UEFI OVMF Code & Vars (prefer Termux edk2-x86_64 or Ubuntu /usr/share/OVMF)
    code_candidates = [
        share_qemu / "edk2-x86_64-code.fd",
        Path("/usr/share/OVMF/OVMF_CODE_4M.fd"),
        Path("/usr/share/OVMF/OVMF_CODE.fd"),
        Path("/usr/share/edk2/x64/OVMF_CODE.4m.fd"),
        Path("/usr/share/edk2/x64/OVMF_CODE.fd"),
    ]
    vars_candidates = [
        share_qemu / "edk2-i386-vars.fd",
        Path("/usr/share/OVMF/OVMF_VARS_4M.fd"),
        Path("/usr/share/OVMF/OVMF_VARS.fd"),
        Path("/usr/share/edk2/x64/OVMF_VARS.4m.fd"),
        Path("/usr/share/edk2/x64/OVMF_VARS.fd"),
    ]

    code_src = next((p for p in code_candidates if p.exists() and p.stat().st_size > 0), None)
    vars_src = next((p for p in vars_candidates if p.exists() and p.stat().st_size > 0), None)
    if not code_src or not vars_src:
        raise RuntimeError("OVMF UEFI firmware files (CODE/VARS) not found in Termux qemu-common or /usr/share/OVMF")

    shutil.copy2(code_src, out_fw_dir / "OVMF_CODE_4M.fd")
    shutil.copy2(vars_src, out_fw_dir / "OVMF_VARS_4M.fd")
    print(f"Staged OVMF firmware: {code_src} + {vars_src}")

    # 2. Copy x86_64 QEMU runtime ROMs/BIOS/keymaps needed via `-L`
    keep_exts = {".bin", ".rom", ".aml"}
    if share_qemu.exists():
        for item in share_qemu.iterdir():
            if item.is_file() and item.suffix in keep_exts:
                shutil.copy2(item, out_fw_dir / item.name)
        keymaps_src = share_qemu / "keymaps"
        if keymaps_src.is_dir():
            keymaps_dst = out_fw_dir / "keymaps"
            keymaps_dst.mkdir(parents=True, exist_ok=True)
            for km in ("en-us", "common", "modifiers"):
                src = keymaps_src / km
                if src.is_file():
                    shutil.copy2(src, keymaps_dst / km)


def main() -> int:
    parser = argparse.ArgumentParser(description="Bundle ARM64 QEMU and OVMF firmware for Windroid 11 APK")
    parser.add_argument("--project-root", default=".", help="Android project root directory")
    args = parser.parse_args()

    project_root = Path(args.project_root).resolve()
    jni_out = project_root / "app" / "src" / "main" / "jniLibs" / "arm64-v8a"
    fw_out = project_root / "app" / "src" / "main" / "assets" / "firmware"

    for tool in ("dpkg-deb", "readelf", "patchelf"):
        if not shutil.which(tool):
            print(f"Error: required tool '{tool}' not found in PATH", file=sys.stderr)
            return 1

    termux_repo, packages = fetch_packages_index()
    deps = resolve_dependencies(packages, SEED_PACKAGES)
    print(f"Resolved {len(deps)} Termux packages for ARM64 QEMU.")

    with tempfile.TemporaryDirectory(prefix="windroid_qemu_") as tmp:
        tmp_dir = Path(tmp)
        deb_dir = tmp_dir / "debs"
        sysroot = tmp_dir / "sysroot"
        deb_dir.mkdir()
        sysroot.mkdir()

        for meta in deps:
            rel_url = meta["Filename"]
            expected_sha = meta.get("SHA256", "")
            url = f"{termux_repo}/{rel_url}"
            deb_path = deb_dir / Path(rel_url).name
            print(f"Fetching {meta['Package']} ({meta.get('Version', '')})...")
            blob = download_bytes(url)
            if expected_sha:
                actual_sha = hashlib.sha256(blob).hexdigest()
                if actual_sha != expected_sha:
                    raise RuntimeError(f"SHA256 mismatch for {rel_url}: expected {expected_sha}, got {actual_sha}")
            deb_path.write_bytes(blob)
            subprocess.check_call(["dpkg-deb", "-x", str(deb_path), str(sysroot)])

        usr = sysroot / "data" / "data" / "com.termux" / "files" / "usr"
        qemu_bin = usr / "bin" / "qemu-system-x86_64"
        qemu_img = usr / "bin" / "qemu-img"
        if not qemu_bin.exists():
            raise RuntimeError(f"qemu-system-x86_64 not found in {usr / 'bin'}")

        staged_libs = index_staged_libs(usr / "lib", sysroot)

        # Trace exact DT_NEEDED closure from qemu-system-x86_64 + qemu-img
        needed_closure: dict[str, Path] = {}
        trace_queue: list[Path] = [qemu_bin]
        if qemu_img.exists():
            trace_queue.append(qemu_img)
        seen_bins: set[Path] = set()

        while trace_queue:
            elf = trace_queue.pop(0).resolve()
            if elf in seen_bins:
                continue
            seen_bins.add(elf)
            for dep_name in parse_elf_needed(elf):
                if dep_name in ANDROID_SYSTEM_LIBS:
                    continue
                if dep_name in needed_closure:
                    continue
                dep_path = staged_libs.get(dep_name)
                if dep_path is None:
                    raise RuntimeError(f"Missing shared library dependency '{dep_name}' required by {elf.name}")
                needed_closure[dep_name] = dep_path
                trace_queue.append(dep_path)

        print(f"Collected {len(needed_closure)} shared library dependencies.")

        if jni_out.exists():
            shutil.rmtree(jni_out)
        jni_out.mkdir(parents=True, exist_ok=True)

        # Build SONAME normalization mapping (all filenames strictly lib*.so)
        soname_map: dict[str, str] = {}
        for orig_name in needed_closure:
            mapped = map_android_soname(orig_name)
            if mapped in soname_map.values() and soname_map.get(orig_name) != mapped:
                raise RuntimeError(f"SONAME collision mapping {orig_name} -> {mapped}")
            soname_map[orig_name] = mapped

        # Copy & patch shared libraries
        copied_targets: dict[Path, Path] = {}
        for orig_name, src_path in needed_closure.items():
            dst_name = soname_map[orig_name]
            dst_path = jni_out / dst_name
            if not dst_path.exists():
                shutil.copy2(src_path, dst_path)
                os.chmod(dst_path, 0o755)
                copied_targets[dst_path] = src_path

        for dst_path in copied_targets:
            patch_elf(dst_path, soname_map, soname=dst_path.name)

        # Copy & patch main executables as lib*.so for nativeLibraryDir execve()
        qemu_dst = jni_out / "libqemu-system-x86_64.so"
        shutil.copy2(qemu_bin, qemu_dst)
        os.chmod(qemu_dst, 0o755)
        patch_elf(qemu_dst, soname_map, soname=None)

        if qemu_img.exists():
            img_dst = jni_out / "libqemu-img.so"
            shutil.copy2(qemu_img, img_dst)
            os.chmod(img_dst, 0o755)
            patch_elf(img_dst, soname_map, soname=None)

        # Verify zero unresolved non-Android NEEDED names remain
        bundled_names = {p.name for p in jni_out.iterdir()}
        for elf in jni_out.iterdir():
            for need in parse_elf_needed(elf):
                if need not in ANDROID_SYSTEM_LIBS and need not in bundled_names:
                    raise RuntimeError(f"Unresolved DT_NEEDED '{need}' in {elf.name}")

        # Stage firmware & BIOS assets
        stage_firmware(usr / "share" / "qemu", fw_out)

    print(f"Successfully bundled QEMU ({len(list(jni_out.iterdir()))} jniLibs) and OVMF firmware.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
