#!/usr/bin/env bash
# Builds app/src/main/assets/presets.zip from the cloned preset/texture packs.
# Layout inside the zip: presets/<Category>/...milk, textures/...
# Skips the "! Transition" set (those are for blending, not watching).
set -euo pipefail
cd "$(dirname "$0")/.."
python3 -I - "$PWD" <<'PY'
import os, sys, zipfile
root = sys.argv[1]
out = os.path.join(root, "app/src/main/assets/presets.zip")
os.makedirs(os.path.dirname(out), exist_ok=True)
sources = [
    ("third_party/presets-cream-of-the-crop", "presets", lambda rel: rel.endswith(".milk") and not rel.startswith("! Transition")),
    ("third_party/presets-milkdrop-texture-pack/textures", "textures", lambda rel: True),
]
n = 0
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for src, prefix, keep in sources:
        base = os.path.join(root, src)
        for d, dirs, files in os.walk(base):
            dirs[:] = sorted(x for x in dirs if x != ".git")
            for f in sorted(files):
                rel = os.path.relpath(os.path.join(d, f), base)
                if keep(rel):
                    z.write(os.path.join(d, f), f"{prefix}/{rel}"); n += 1
print(f"{n} files -> {out} ({os.path.getsize(out) / 1e6:.1f} MB)")
PY
