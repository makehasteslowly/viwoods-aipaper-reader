#!/usr/bin/env python3
"""
patch_services.py - remove the Viwoods "eink project" notification allowlist
from a services.jar pulled from YOUR OWN device.

Viwoods firmware adds a check to NotificationManagerService.enqueueNotificationInternal:

    if (!ALLOWED_PKGS.contains(pkg)) {
        Slog.i(TAG, "eink project,Blocked notification from package: " + pkg);
        return false;
    }

This script finds the `if-nez vX, <allow>` branch that guards that block and
rewrites it to an unconditional `goto/16 <allow>`. That instruction is the same
size, so nothing else moves. Then it fixes the dex header checksums and rebuilds
the jar.

Usage:
    python3 patch_services.py services.jar services.patched.jar
    zipalign -f -p 4 services.patched.jar services.aligned.jar   # recommended

Requires: python3, and `dexdump` from Android SDK build-tools on PATH
(or set DEXDUMP=/path/to/dexdump).
"""
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
import zlib

MARKER = "eink project,Blocked notification from package"
METHOD = "NotificationManagerService.enqueueNotificationInternal"


def die(msg):
    sys.exit(f"error: {msg}")


def find_patch_site(dex_path, dexdump):
    """Return (file_offset, branch_offset_units, code) or None."""
    out = subprocess.run([dexdump, "-d", dex_path], capture_output=True, text=True, errors="replace").stdout
    lines = out.splitlines()
    for i, line in enumerate(lines):
        if MARKER not in line:
            continue
        # Look back up to 40 lines, staying inside the target method.
        window = lines[max(0, i - 40):i]
        if not any(METHOD in l for l in lines[max(0, i - 2000):i]):
            continue
        for back in reversed(window):
            m = re.match(r"^([0-9a-f]{6}): (39[0-9a-f]{2}) ([0-9a-f]{4})\s+\|([0-9a-f]{4}): if-nez v\d+, ([0-9a-f]{4}) // ([+-][0-9a-f]+)", back)
            if m:
                file_off = int(m.group(1), 16)
                rel = int(m.group(6), 16)
                return file_off, rel, back.strip()
            if re.search(r"\|[0-9a-f]{4}: goto(/16)? ", back) and "ALLOWED_PKGS" not in back:
                return "already"
            if "ALLOWED_PKGS" in back:
                break
    return None


def fix_dex_header(d):
    d[12:32] = hashlib.sha1(d[32:]).digest()
    d[8:12] = (zlib.adler32(bytes(d[12:])) & 0xFFFFFFFF).to_bytes(4, "little")


def main():
    if len(sys.argv) != 3:
        die(__doc__)
    src, dst = sys.argv[1], sys.argv[2]
    dexdump = os.environ.get("DEXDUMP") or shutil.which("dexdump")
    if not dexdump:
        die("dexdump not found (Android SDK build-tools); set DEXDUMP=...")

    zin = zipfile.ZipFile(src)
    dex_names = sorted(n for n in zin.namelist() if re.fullmatch(r"classes\d*\.dex", n))
    patched_name, patched_bytes = None, None

    with tempfile.TemporaryDirectory() as tmp:
        for name in dex_names:
            p = os.path.join(tmp, name)
            with open(p, "wb") as f:
                f.write(zin.read(name))
            site = find_patch_site(p, dexdump)
            if not site:
                continue
            if site == "already":
                sys.exit(f"[{name}] already patched - nothing to do")
            off, rel, desc = site
            d = bytearray(open(p, "rb").read())
            if d[off] != 0x39:
                die(f"unexpected opcode at {off:#x}: {d[off:off+4].hex()}")
            print(f"[{name}] found: {desc}")
            # goto/16 +rel : 29 00 <rel16 little-endian>
            d[off:off + 4] = bytes([0x29, 0x00]) + (rel & 0xFFFF).to_bytes(2, "little")
            fix_dex_header(d)
            patched_name, patched_bytes = name, bytes(d)
            print(f"[{name}] patched at {off:#x} -> goto/16 {rel:+#x}")
            break

    if not patched_name:
        if any(MARKER.encode() in zin.read(n) for n in dex_names):
            die("marker string found but the branch pattern was not recognized; patch manually (see README)")
        die("no Viwoods notification allowlist found - this jar may already be patched or not need it")

    zout = zipfile.ZipFile(dst, "w")
    for info in zin.infolist():
        data = patched_bytes if info.filename == patched_name else zin.read(info.filename)
        zi = zipfile.ZipInfo(info.filename, info.date_time)
        zi.compress_type = info.compress_type   # keep dex entries STORED
        zi.external_attr = info.external_attr
        zout.writestr(zi, data)
    zout.close()
    print(f"wrote {dst}  (now run: zipalign -f -p 4 {dst} <aligned.jar>)")


if __name__ == "__main__":
    main()
