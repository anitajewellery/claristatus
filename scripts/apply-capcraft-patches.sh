#!/usr/bin/env bash
# Apply ClariStatus's library/handoff patch to the capcraft submodule
# checkout. The submodule stays pinned to pristine upstream
# (bearcraft-studios/capcraft-android @ 31b4109); this patch is the only
# divergence and is part of the AGPL corresponding source.
# Idempotent: safe to run on an already-patched tree.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ ! -d capcraft/src/crates/capcraft-android ]; then
  echo "capcraft submodule missing; run: git submodule update --init --recursive" >&2
  exit 1
fi

for patch in patches/capcraft/*.patch; do
  if git -C capcraft apply --reverse --check "../$patch" 2>/dev/null; then
    echo "already applied: $patch"
  else
    echo "applying: $patch"
    git -C capcraft apply "../$patch"
  fi
done
echo "capcraft patches OK"
