#!/usr/bin/env python3
"""Fill an Android EMULATOR with sample files for testing the storage cleaner.

    python scripts/seed.py emulator-5554 [--profile full|small|none] [--root /storage/emulated/0]

Every run first removes what the previous run created (listed in Download/.diskpulse-seed.txt on
the device); "none" stops there. Real phones are refused. Needs Pillow; ffmpeg comes from
imageio-ffmpeg, installed on first use into a venv inside the work folder
(%TEMP%/diskpulse-seed, or DISKPULSE_SEED_WORK). DISKPULSE_SEED_APK picks the sample APK.
"""
import argparse
import os
import re
import shlex
import shutil
import subprocess
import sys
import tarfile
import tempfile
import time
from datetime import datetime, timedelta, timezone
from pathlib import Path, PurePosixPath

sys.dont_write_bytecode = True  # leave no __pycache__ in the repository

ADB = Path(os.environ.get("LOCALAPPDATA", "")) / "Android/Sdk/platform-tools/adb.exe"
MANIFEST = "Download/.diskpulse-seed.txt"
REMOTE = "/data/local/tmp/diskpulse-seed"
SCAN = "content call --uri content://media --method scan_volume --arg external_primary"
TRASHED = re.compile(r"\.trashed-\d+-(.+)")
q = shlex.quote


def adb(serial, *args, check=True):
    """The only way this tool reaches a device, so a real phone can never be touched."""
    if not isinstance(serial, str) or not re.fullmatch(r"emulator-\d+", serial):
        sys.exit(f"Refused: {serial!r} is not an emulator. Use a serial such as emulator-5554.")
    run = subprocess.run([str(ADB), "-s", serial, *args], capture_output=True)
    out = run.stdout.decode("utf-8", "replace")
    if check and run.returncode:
        err = run.stderr.decode("utf-8", "replace")
        sys.exit(f"adb {' '.join(args)[:300]} failed ({run.returncode}):\n{out[-1500:]}{err[-1500:]}")
    return out


def check_root(root):
    path = root.rstrip("/")
    if not re.match(r"(/storage/[^/]+|/sdcard)(/|$)", path) or ".." in path.split("/"):
        sys.exit(f"Refused: --root {root!r} is not inside shared storage.")
    return path


def parse_manifest(text):
    """Lines are `f<TAB>size<TAB>path` or `d<TAB><TAB>path`, paths relative to the root."""
    files, dirs = {}, []
    for line in text.splitlines():
        parts = line.split("\t", 2)
        if len(parts) != 3 or any(p in ("", ".", "..") for p in parts[2].split("/")):
            continue
        if parts[0] == "f" and parts[1].isdigit():
            files[parts[2]] = int(parts[1])
        elif parts[0] == "d":
            dirs.append(parts[2])
    return files, dirs


def plan_removal(manifest, listing):
    """Pick from what is on the device ({path: size}) only what the manifest says we made.

    A file we made may since have been trashed: Android 11 renames it in place, Android 17 also
    moves it under .trash-storage/. Those count only when the size still matches.
    """
    files, dirs = parse_manifest(manifest)
    doomed, mirrors = [], set()
    for path, size in listing.items():
        if path in files:
            doomed.append(path)
            continue
        folder, _, name = path.removeprefix(".trash-storage/").rpartition("/")
        match = TRASHED.fullmatch(name)
        if match and files.get(f"{folder}/{match[1]}" if folder else match[1]) == size:
            doomed.append(path)
            if path.startswith(".trash-storage/"):
                mirrors.update(str(p) for p in PurePosixPath(path).parents
                               if str(p) not in (".", ".trash-storage"))
    return doomed, sorted(set(dirs) | mirrors, key=lambda d: (-d.count("/"), d))


def listing(serial, root):
    out = adb(serial, "shell", f"cd {q(root)} && find . -type f -exec stat -c '%s %n' {{}} +", check=False)
    rows = (line.partition(" ") for line in out.splitlines())
    return {path.removeprefix("./"): int(size) for size, _, path in rows if size.isdigit()}


def on_paths(serial, root, command, paths, work, check=True):
    """Run `command` in root with the paths as arguments, safe for any character in a name."""
    if not paths:
        return
    local = work / "paths.lst"
    local.write_bytes(b"".join(p.encode() + b"\0" for p in paths))
    adb(serial, "push", str(local), f"{REMOTE}/paths.lst")
    adb(serial, "shell", f"cd {q(root)} && xargs -0 {command} < {REMOTE}/paths.lst", check=check)


def remove_seeded(serial, root, work):
    """Remove the previous run. Returns (files removed, folders that run had created)."""
    manifest = adb(serial, "shell", f"cat {q(f'{root}/{MANIFEST}')} 2>/dev/null", check=False)
    if not manifest:
        return 0, []
    present = listing(serial, root)
    if MANIFEST not in present:
        sys.exit("Could not list the storage, so nothing was removed.")
    files, dirs = plan_removal(manifest, present)
    on_paths(serial, root, "rm -f --", files, work)  # stops here on failure, keeping the manifest
    on_paths(serial, root, "rm -f --", [MANIFEST], work)
    on_paths(serial, root, "rmdir -- 2>/dev/null", dirs, work, check=False)  # only empty ones go
    return len(files), parse_manifest(manifest)[1]


def deploy(serial, root, tree, work, old_dirs):
    """Manifest first, then one tar push and untar. Existing files are never overwritten."""
    dirs = sorted(p.relative_to(tree).as_posix() for p in tree.rglob("*") if p.is_dir())
    local = sorted(p.relative_to(tree).as_posix() for p in tree.rglob("*") if p.is_file())
    taken = {p.lower() for p in listing(serial, root)}  # shared storage ignores case
    existing = adb(serial, "shell", f"cd {q(root)} && find . -type d", check=False).splitlines()
    existing = {d.removeprefix("./").lower() for d in existing}
    files = [f for f in local if f.lower() not in taken]
    if len(files) != len(local):
        print(f"  kept {len(local) - len(files)} file(s) already on the device, not overwritten")

    archive = work / "seed.tar"
    with tarfile.open(archive, "w", format=tarfile.GNU_FORMAT, encoding="utf-8") as tar:
        def clean(info):
            info.uid = info.gid = 0
            info.uname = info.gname = ""
            info.mode, info.mtime = 0o660, int(info.mtime)
            return info
        for rel in files:
            tar.add(tree / rel, arcname=rel, filter=clean)

    free = int(adb(serial, "shell", "df -k /data | tail -1").split()[3]) * 1024
    need = 2 * archive.stat().st_size + 300 * 1024 * 1024
    if free < need:
        sys.exit(f"Not enough space on the emulator: {free >> 20} MB free, {need >> 20} MB needed. "
                 "Try --profile small.")

    lines = [f"f\t{(tree / f).stat().st_size}\t{f}" for f in files]
    lines += [f"d\t\t{d}" for d in dirs if d.lower() not in existing or d in old_dirs]
    manifest = work / "manifest.txt"
    manifest.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    on_paths(serial, root, "mkdir -p --", dirs, work)
    adb(serial, "push", str(manifest), f"{root}/{MANIFEST}")
    adb(serial, "push", str(archive), f"{REMOTE}/seed.tar")
    adb(serial, "shell", f"tar -xof {REMOTE}/seed.tar -C {q(root)}")
    archive.unlink()


def move_to_trash(serial, root, rel):
    """Ask MediaStore to trash the file; rename it by hand if that is not possible.

    With a --root below the volume, MediaStore is skipped: Android 17 would move the file to
    the volume's .trash-storage/, outside the root, where "none" would not find it.
    """
    path = f"{root}/{rel}"
    where = q(f"_data='{path}'")
    row = adb(serial, "shell", "content query --uri content://media/external/file "
                              f"--projection _id --where {where}", check=False)
    found = re.search(r"_id=(\d+)", row)
    if found and re.fullmatch(r"/storage/emulated/\d+", root):
        adb(serial, "shell", "content update --uri content://media/external/images/media/"
                             f"{found[1]} --bind is_trashed:i:1", check=False)
    if adb(serial, "shell", f"test -e {q(path)} && echo yes", check=False).strip() != "yes":
        return "MediaStore is_trashed"
    folder, _, name = path.rpartition("/")
    expires = int(time.time()) + 30 * 86400
    adb(serial, "shell", f"mv {q(path)} {q(f'{folder}/.trashed-{expires}-{name}')}")
    return "renamed to .trashed-"


def verify(serial, root, videos):
    """Every visible video must be in MediaStore with its duration and date taken."""
    out = adb(serial, "shell", "content query --uri content://media/external/video/media "
                               "--projection _data:duration:datetaken")
    rows = {m[1]: (m[2], m[3]) for m in
            re.finditer(r"_data=(.*), duration=(\w+), datetaken=(\w+)\s*$", out, re.M)}
    bad = []
    for rel, seconds in videos:
        duration, taken = rows.get(f"{root}/{rel}", ("NULL", "NULL"))
        if not duration.isdigit() or abs(int(duration) / 1000 - seconds) > 1 or not taken.isdigit():
            bad.append(f"{rel}: duration={duration} datetaken={taken}")
    print(f"  MediaStore: {len(videos) - len(bad)}/{len(videos)} videos have duration and date taken")
    return bad


def main():
    args = argparse.ArgumentParser(description="Fill an Android emulator with sample files.")
    args.add_argument("serial", help="emulator serial, e.g. emulator-5554")
    args.add_argument("--profile", choices=["full", "small", "none"], default="full",
                      help="full: about 1.5 GB, small: about 300 MB, none: only remove")
    args.add_argument("--root", default="/storage/emulated/0")
    args = args.parse_args()
    start = time.time()
    serial, root = args.serial, check_root(args.root)

    if adb(serial, "shell", "getprop sys.boot_completed").strip() != "1":
        sys.exit("The emulator has not finished booting.")
    root = check_root(adb(serial, "shell", f"readlink -f {q(root)}").strip())  # MediaStore wants real paths
    if adb(serial, "shell", f"test -d {q(root)} && echo yes", check=False).strip() != "yes":
        sys.exit(f"--root {root} does not exist on the emulator. Create it first.")
    work = Path(os.environ.get("DISKPULSE_SEED_WORK") or Path(tempfile.gettempdir()) / "diskpulse-seed")
    work.mkdir(parents=True, exist_ok=True)
    adb(serial, "shell", f"mkdir -p {REMOTE}")
    try:
        plan = None
        if args.profile != "none":
            import seed_files  # needs Pillow, which "none" does not
            stamp, zone = adb(serial, "shell", "date '+%s %z'").split()
            offset = timedelta(hours=int(zone[1:3]), minutes=int(zone[3:])) * (-1 if zone[0] == "-" else 1)
            now = datetime.fromtimestamp(int(stamp), timezone(offset))
            apk = os.environ.get("DISKPULSE_SEED_APK")
            if not apk:  # any small system app is a real, valid APK
                source = adb(serial, "shell", "find /system/app -name '*.apk' -size +20k | head -1").strip()
                apk = work / "contoh.apk"
                adb(serial, "pull", source, str(apk))
            tree = work / "tree"
            shutil.rmtree(tree, ignore_errors=True)
            print("Building files on this PC ...")
            plan = seed_files.build(tree, args.profile, now, work, Path(apk))

        removed, old_dirs = remove_seeded(serial, root, work)
        print(f"  removed {removed} file(s) from the previous run")
        if plan:
            print(f"Copying {plan.size / 2**20:.0f} MB to {serial}:{root} ...")
            deploy(serial, root, tree, work, set(old_dirs))
            shutil.rmtree(tree)  # up to 1.5 GB, no reason to keep it on the PC
        adb(serial, "shell", SCAN)
        if not plan:
            print(f"Done in {time.time() - start:.0f} s.")
            return

        how = {move_to_trash(serial, root, rel) for rel in plan.trash}
        adb(serial, "shell", SCAN)
        bad = verify(serial, root, plan.videos)
        for category, count in plan.counts.items():
            print(f"  {category:<20}{count:>4} file(s)")
        print(f"  {'empty folders':<20}{plan.empty_folders:>4}")
        print(f"  trash done by: {', '.join(sorted(how))}")
        print(f"Done in {time.time() - start:.0f} s.")
        if bad:
            sys.exit("MediaStore is missing data for:\n  " + "\n  ".join(bad))
    finally:
        adb(serial, "shell", f"rm -rf {REMOTE}", check=False)


if __name__ == "__main__":
    main()
