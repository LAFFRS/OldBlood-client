#!/usr/bin/env bash
# Publishes the built OldBlood client into the game server's download folder
# (server/data/client-files, or $CLIENT_FILES_DIR), where /api/client-files serves it.
#
#   oldblood/publish.sh [hd-dist-folder]
#
# Build first (see BUILD.md). Everything is put together in a new folder next to the live one
# (client-files.next), checked, and then swapped in with two renames, so players never download a
# half-written set. Anything else in the live folder (OldBlood HD in hd/, .gitignore) is carried over.
#
# OldBlood HD is not built here: it is a hand-updated file. When hd-dist-folder is given (at home the
# default is D:/OldBlood-117HD/dist), its oldblood-hd.jar + oldblood-hd.json replace the published HD,
# but only if the jar matches the json's sha256. Pass "" to keep the published HD as it is.
# Safe while the server runs: players get the new files the next time they start the launcher or
# switch OldBlood HD on.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="${CLIENT_FILES_DIR:-../server/data/client-files}"
OUT="${OUT%/}"
NEXT="$OUT.next"
OLD="$OUT.old.$(date +%s)"
HD_DIST="${1-D:/OldBlood-117HD/dist}"
BUILT=runelite-client/build/oldblood/client
LAUNCHER=oldblood-launcher/build/libs/OldBlood.jar

[ -f "$BUILT/bootstrap.json" ] || { echo "build the client first: gradle :client:oldbloodClientFiles :launcher:jar" >&2; exit 1; }
[ -f "$LAUNCHER" ] || { echo "build the launcher first: gradle :client:oldbloodClientFiles :launcher:jar" >&2; exit 1; }

sha() { sha256sum "$1" | cut -d' ' -f1; }
# The launcher compares itself with bootstrap.json's "launcher" entry, so both must come from one build.
want_launcher="$(tr -d '\r\n' < "$BUILT/bootstrap.json" | sed -n 's/.*"launcher" *: *{[^}]*"sha256" *: *"\([0-9a-f]\{64\}\)".*/\1/p')"
[ -n "$want_launcher" ] || { echo "bootstrap.json has no launcher entry: rebuild with :client:oldbloodClientFiles" >&2; exit 1; }
[ "$want_launcher" = "$(sha "$LAUNCHER")" ] || { echo "OldBlood.jar is not the one bootstrap.json describes: build :client:oldbloodClientFiles and :launcher:jar together" >&2; exit 1; }

# 1. The new set, in client-files.next.
rm -rf "$NEXT"
mkdir -p "$NEXT/client/repository"
if [ -d "$OUT" ]; then
  # carry over everything that isn't the client or the launcher (hd/, .gitignore, ...)
  for item in "$OUT"/* "$OUT"/.[!.]*; do
    [ -e "$item" ] || continue
    case "$(basename "$item")" in client|OldBlood.jar) continue ;; esac
    cp -a "$item" "$NEXT/"
  done
fi
cp "$BUILT"/repository/*.jar "$NEXT/client/repository/"
cp "$BUILT/bootstrap.json" "$NEXT/client/bootstrap.json"
cp "$LAUNCHER" "$NEXT/OldBlood.jar"
# OldBlood.exe with its own Java (oldblood/build-windows.ps1), when this build made one; otherwise the
# published zip was carried over above.
WINDOWS_ZIP=oldblood-launcher/build/windows/OldBlood-Windows.zip
if [ -f "$WINDOWS_ZIP" ]; then cp "$WINDOWS_ZIP" "$NEXT/OldBlood-Windows.zip"; fi

if [ -n "$HD_DIST" ]; then
  if [ -f "$HD_DIST/oldblood-hd.jar" ] && [ -f "$HD_DIST/oldblood-hd.json" ]; then
    want="$(sed -n 's/.*"sha256"[^"]*"\([0-9a-fA-F]\{64\}\)".*/\1/p' "$HD_DIST/oldblood-hd.json" | tr 'A-F' 'a-f')"
    if [ -n "$want" ] && [ "$want" = "$(sha "$HD_DIST/oldblood-hd.jar")" ]; then
      mkdir -p "$NEXT/hd"
      cp "$HD_DIST/oldblood-hd.jar" "$HD_DIST/oldblood-hd.json" "$NEXT/hd/"
      echo "OldBlood HD $(sed -n 's/.*"version"[^"]*"\([^"]*\)".*/\1/p' "$HD_DIST/oldblood-hd.json") from $HD_DIST"
    else
      echo "OldBlood HD not replaced: $HD_DIST/oldblood-hd.jar doesn't match the sha256 in oldblood-hd.json" >&2
    fi
  else
    echo "OldBlood HD not replaced: no oldblood-hd.jar + oldblood-hd.json in $HD_DIST" >&2
  fi
fi

# 2. Check the new set: every jar bootstrap.json lists is there with its sha256, and nothing else.
listed=0
while read -r name hash; do
  [ -f "$NEXT/client/repository/$name" ] || { echo "publish check failed: $name is missing" >&2; exit 1; }
  [ "$(sha "$NEXT/client/repository/$name")" = "$hash" ] || { echo "publish check failed: $name doesn't match its sha256" >&2; exit 1; }
  listed=$((listed + 1))
done < <(tr -d '\r' < "$NEXT/client/bootstrap.json" | sed -n 's/.*"name": *"\([^"]*\)".*"sha256": *"\([0-9a-f]\{64\}\)".*/\1 \2/p')
[ "$listed" -gt 0 ] || { echo "publish check failed: bootstrap.json lists no jars" >&2; exit 1; }
[ "$listed" -eq "$(ls "$NEXT/client/repository" | wc -l)" ] || { echo "publish check failed: jars that bootstrap.json doesn't list" >&2; exit 1; }

# 3. Swap: live -> client-files.old, next -> live. Windows refuses to rename a folder while a file in it
# is being downloaded, so keep trying for up to two minutes.
retry_mv() {
  local i
  for i in $(seq 1 60); do
    mv "$1" "$2" 2>/dev/null && return 0
    sleep 2
  done
  return 1
}
rm -rf "$OUT".old.* 2>/dev/null || true  # left over from an earlier publish
if [ -d "$OUT" ]; then
  retry_mv "$OUT" "$OLD" || { rm -rf "$NEXT"; echo "publish failed: $OUT stayed in use; the old files are still live" >&2; exit 1; }
fi
if ! retry_mv "$NEXT" "$OUT"; then
  if [ -d "$OLD" ]; then mv "$OLD" "$OUT"; fi
  echo "publish failed: could not move the new files into place; the old files are still live" >&2
  exit 1
fi
rm -rf "$OLD" 2>/dev/null || echo "note: $OLD is still in use; the next publish removes it" >&2
launcher_version="$(tr -d '\r\n' < "$OUT/client/bootstrap.json" | sed -n 's/.*"launcher" *: *{[^}]*"version" *: *"\([^"]*\)".*/\1/p')"
echo "published client $(sed -n 's/.*"version": *"\([^"]*\)".*/\1/p' "$OUT/client/bootstrap.json" | head -1): $listed jars, launcher $launcher_version -> $OUT"
