#!/usr/bin/env bash
# Prints the version of the next desktop build. The last released one is the highest `desktop-vX.Y.Z` tag, so a release
# needs no commit to develop. First release: the version in apps/desktop/package.json.
#   next-desktop-version.sh <patch|minor|major> [exact version] < list of tags, one per line
set -euo pipefail
bump="${1:-patch}"
exact="${2:-}"
last=$(sed -nE 's#^(refs/tags/)?desktop-v([0-9]+\.[0-9]+\.[0-9]+)$#\2#p' | sort -t. -k1,1n -k2,2n -k3,3n | tail -1)
number='^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$'

if [ -n "$exact" ]; then
  exact="${exact#desktop-}"; exact="${exact#v}"
  [[ "$exact" =~ $number ]] || { echo "The version must look like 1.2.3." >&2; exit 1; }
  highest=$(printf '%s\n%s\n' "${last:-0.0.0}" "$exact" | sort -t. -k1,1n -k2,2n -k3,3n | tail -1)
  # An installed app never goes back: a lower or equal version would reach nobody.
  if [ "$exact" = "$last" ] || [ "$highest" != "$exact" ]; then echo "The version must be above the last release, $last." >&2; exit 1; fi
  echo "$exact"; exit 0
fi

if [ -z "$last" ]; then
  node -p "require('$(cd "$(dirname "$0")/../.." && pwd)/apps/desktop/package.json').version"; exit 0
fi
IFS=. read -r major minor patch <<< "$last"
case "$bump" in
  major) echo "$((major + 1)).0.0" ;;
  minor) echo "$major.$((minor + 1)).0" ;;
  patch) echo "$major.$minor.$((patch + 1))" ;;
  *) echo "Choose patch, minor or major." >&2; exit 1 ;;
esac
