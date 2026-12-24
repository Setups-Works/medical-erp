#!/usr/bin/env bash
# Prints the backend test classes of one shard, as a Surefire includes file (Deploy API runs the shards in parallel).
# The list is read from the source tree on every run, so a new test class is always in exactly one shard.
# Usage: scripts/ci/backend-test-shard.sh <shard 1..total> <total>
set -euo pipefail
export LC_ALL=C

shard=${1:?shard number}
total=${2:?number of shards}
if ! [[ $shard =~ ^[1-9][0-9]*$ && $total =~ ^[1-9][0-9]*$ ]] || ((shard > total)); then
  echo "shard must be between 1 and total" >&2
  exit 2
fi
cd "$(dirname "$0")/../../backend/marunthagam-api/src/test/java"

# Same names Surefire picks up by default.
all=$(find . -type f \( -name 'Test*.java' -o -name '*Test.java' -o -name '*Tests.java' -o -name '*TestCase.java' \) | sed 's|^\./||' | sort)
# @SpringBootTest classes start a Spring context and a database (seconds each): deal those out evenly first.
heavy=$(printf '%s\n' "$all" | xargs grep -l '@SpringBootTest' | sort)
light=$(comm -23 <(printf '%s\n' "$all") <(printf '%s\n' "$heavy"))
printf '%s\n%s\n' "$heavy" "$light" | awk -v s="$shard" -v t="$total" 'NF && (n++ % t) == s - 1'
