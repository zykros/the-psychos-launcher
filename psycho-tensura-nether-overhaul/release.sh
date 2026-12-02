#!/bin/sh
# Builds the mod and publishes it in release/: the jar, and latest.json,
# which The Psychos launcher reads to offer the new version under
# Share > Check for updates. Run from this folder after bumping mod_version. (The launcher does not read this latest.json yet.)
set -eu
cd "$(dirname "$0")"
version=$(sed -n 's/^mod_version=//p' gradle.properties)
minecraft=$(sed -n 's/^minecraft_version=//p' gradle.properties)
gradle runGametest build --no-daemon -q
jar="psycho-tensura-nether-overhaul-$version.jar"
rm -f release/psycho-tensura-nether-overhaul-*.jar
cp "build/libs/$jar" "release/$jar"
sha512=$(sha512sum "release/$jar" | cut -d' ' -f1)
size=$(wc -c < "release/$jar" | tr -d ' ')
cat > release/latest.json <<JSON
{
  "version": "$version",
  "file": "$jar",
  "sha512": "$sha512",
  "size": $size,
  "minecraft": "$minecraft"
}
JSON
echo "Published $jar in release/. Update the README, then commit and push to main."
