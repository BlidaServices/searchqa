#!/usr/bin/env bash
# Wait for the GitHub Actions build of the current commit, then notify the
# phone (sound + heads-up) with the direct APK link.
# It does NOT download or install anything: the workflow already publishes the
# APK to the "latest" release.
#
# Usage: scripts/watch_build.sh [repo]
# Default repo: BlidaServices/searchqa

set -euo pipefail

REPO="${1:-BlidaServices/searchqa}"
WORKFLOW="build.yml"
DOWNLOAD_URL="https://github.com/${REPO}/releases/download/latest/app-debug.apk"
RELEASE_URL="https://github.com/${REPO}/releases/tag/latest"

cd "$(dirname "$0")/.."
NOTIFY="scripts/notify.sh"
notify() { "$NOTIFY" "$@" || true; }

SHA="$(git rev-parse HEAD)"

# Find the run for this commit (the workflow runs on push).
RUN_ID=""
for _ in $(seq 1 30); do
  RUN_ID="$(gh run list -R "$REPO" --workflow "$WORKFLOW" --limit 10 \
    --json databaseId,headSha -q ".[] | select(.headSha == \"$SHA\") | .databaseId" | head -1)"
  [ -n "$RUN_ID" ] && break
  sleep 5
done

if [ -z "$RUN_ID" ]; then
  notify "لا يوجد بناء لهذا الكوميت" "لم أجد تشغيلاً للكوميت ${SHA:0:7}"
  exit 1
fi

echo "==> Watching run $RUN_ID (${SHA:0:7})"
if gh run watch "$RUN_ID" -R "$REPO" --exit-status >/dev/null 2>&1; then
  notify "اكتمل البناء ✅" "النسخة جاهزة — اضغط للتحميل" "$DOWNLOAD_URL"
  echo "$DOWNLOAD_URL"
else
  notify "فشل البناء ❌" "راجع السجل" "https://github.com/${REPO}/actions/runs/${RUN_ID}"
  exit 1
fi
