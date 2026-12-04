#!/bin/sh
# Packs the shaders into release/PsychoTensuraShaders-<version>.zip and writes release/latest.json.
# The version is the line "version=" in shaders/pack.properties. Run from this folder.
set -eu
cd "$(dirname "$0")"
python3 tools/make_programs.py
python3 tools/make_constellations.py
version=$(sed -n 's/^version=//p' shaders/pack.properties)
zip="PsychoTensuraShaders-$version.zip"
mkdir -p release
find release -name 'PsychoTensuraShaders-*.zip' -delete
python3 - "$zip" <<'PY'
import os, sys, zipfile
with zipfile.ZipFile(os.path.join('release', sys.argv[1]), 'w', zipfile.ZIP_DEFLATED) as z:
    for folder, _, files in sorted(os.walk('shaders')):
        for name in sorted(files):
            z.write(os.path.join(folder, name))
PY
sha512=$(sha512sum "release/$zip" | cut -d' ' -f1)
size=$(wc -c < "release/$zip" | tr -d ' ')
cat > release/latest.json <<JSON
{
  "version": "$version",
  "file": "$zip",
  "sha512": "$sha512",
  "size": $size,
  "minecraft": "1.21.1"
}
JSON
echo "Published $zip in release/. Update the README, then commit and push to main."
