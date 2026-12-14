#!/usr/bin/env bash
# Copies the built OldBlood client files into the game server's download folder
# (server/data/client-files, or $CLIENT_FILES_DIR), where /api/client-files serves them.
#
#   oldblood/publish.sh [hd-dist-folder]
#
# Build first (see BUILD.md). The HD plugin comes from hd-dist-folder (default D:/OldBlood-117HD/dist):
# oldblood-hd.jar plus oldblood-hd.json ({ "version", "sha256", "pluginClass" }); it is skipped when
# either is missing or the jar doesn't match the json's sha256. Safe while the server runs: players
# get the new files the next time they start the launcher or switch OldBlood HD on.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="${CLIENT_FILES_DIR:-../server/data/client-files}"
HD_DIST="${1:-D:/OldBlood-117HD/dist}"

[ -f runelite-client/build/oldblood/client/bootstrap.json ] || { echo "build the client first: gradle :client:oldbloodClientFiles" >&2; exit 1; }
[ -f oldblood-launcher/build/libs/OldBlood.jar ] || { echo "build the launcher first: gradle :launcher:jar" >&2; exit 1; }

mkdir -p "$OUT/client/repository" "$OUT/hd"
# jars first, bootstrap.json last, so a launcher never sees a list naming a jar that isn't there yet
cp runelite-client/build/oldblood/client/repository/*.jar "$OUT/client/repository/"
cp runelite-client/build/oldblood/client/bootstrap.json "$OUT/client/bootstrap.json.tmp"
mv -f "$OUT/client/bootstrap.json.tmp" "$OUT/client/bootstrap.json"
# drop jars the new list doesn't name
for jar in "$OUT"/client/repository/*.jar; do
  name="$(basename "$jar")"
  grep -q "\"name\": \"$name\"" "$OUT/client/bootstrap.json" || rm -f "$jar"
done
cp oldblood-launcher/build/libs/OldBlood.jar "$OUT/OldBlood.jar"
echo "client $(grep -c '"sha256"' "$OUT/client/bootstrap.json") jars and OldBlood.jar -> $OUT"

if [ -f "$HD_DIST/oldblood-hd.jar" ] && [ -f "$HD_DIST/oldblood-hd.json" ]; then
  want="$(sed -n 's/.*"sha256"[^"]*"\([0-9a-fA-F]\{64\}\)".*/\1/p' "$HD_DIST/oldblood-hd.json" | tr 'A-F' 'a-f')"
  got="$(sha256sum "$HD_DIST/oldblood-hd.jar" | cut -d' ' -f1)"
  if [ -n "$want" ] && [ "$want" = "$got" ]; then
    # jar first, manifest last: the manifest is what tells clients a new version exists
    cp "$HD_DIST/oldblood-hd.jar" "$OUT/hd/oldblood-hd.jar.tmp" && mv -f "$OUT/hd/oldblood-hd.jar.tmp" "$OUT/hd/oldblood-hd.jar"
    cp "$HD_DIST/oldblood-hd.json" "$OUT/hd/oldblood-hd.json"
    echo "OldBlood HD $(sed -n 's/.*"version"[^"]*"\([^"]*\)".*/\1/p' "$HD_DIST/oldblood-hd.json") -> $OUT/hd"
  else
    echo "OldBlood HD skipped: $HD_DIST/oldblood-hd.jar doesn't match the sha256 in oldblood-hd.json" >&2
  fi
else
  echo "OldBlood HD skipped: no oldblood-hd.jar + oldblood-hd.json in $HD_DIST" >&2
fi
