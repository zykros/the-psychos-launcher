#!/bin/sh
# Starts the picture game (once) and keeps it running. It obeys run/script.txt and runs
# it again whenever that file changes; pictures land in run/screenshots.
#   ./shoot.sh              with the pack in this folder's parent
#   PACK=name ./shoot.sh    with some other pack already in run/shaderpacks
cd "$(dirname "$0")"
mkdir -p run/shaderpacks run/config
rm -rf run/shaderpacks/PsychoTensuraShaders && mkdir -p run/shaderpacks/PsychoTensuraShaders && ln -sfn "$(cd ../shaders && pwd)" run/shaderpacks/PsychoTensuraShaders/shaders
printf 'shaderPack=%s\nenableShaders=true\n' "${PACK:-PsychoTensuraShaders}" > run/config/iris.properties
touch run/script.txt
SHOT_SCRIPT="$(pwd)/run/script.txt" LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1280x720x24" gradle runClientShot --no-daemon -q --max-workers=1
