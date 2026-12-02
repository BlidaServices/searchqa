#!/usr/bin/env bash
# Build the searchqa APK on GitHub Actions, replace the "latest" release asset
# in place, and notify on the phone (sound + heads-up) with the download link.
#
# Usage: scripts/build_and_notify.sh [repo] [branch]
#   repo   defaults to BlidaServices/searchqa
#   branch defaults to the current git branch (fallback: main)
#
# Requires: gh (authenticated), termux-api (for notifications).

set -euo pipefail

REPO="${1:-BlidaServices/searchqa}"
BRANCH="${2:-$(git rev-parse --abbrev-ref HEAD 2>/dev/null || echo main)}"
WORKFLOW="build.yml"
DOWNLOAD_URL="https://github.com/${REPO}/releases/download/latest/app-debug.apk"
RELEASE_URL="https://github.com/${REPO}/releases/tag/latest"
TMP_DIR="${TMPDIR:-/data/data/com.termux/files/usr/tmp}/searchqa-apk"

cd "$(dirname "$0")/.."
NOTIFY="scripts/notify.sh"

notify() { "$NOTIFY" "$@" || true; }

if ! gh auth status >/dev/null 2>&1; then
  notify "Build searchqa ❌" "غير مسجّل الدخول في gh" "$RELEASE_URL"
  exit 1
fi

echo "==> Triggering $WORKFLOW on $REPO ($BRANCH)"
gh workflow run "$WORKFLOW" -R "$REPO" --ref "$BRANCH"
sleep 8

RUN_ID="$(gh run list -R "$REPO" --workflow "$WORKFLOW" --branch "$BRANCH" \
  --limit 1 --json databaseId -q '.[0].databaseId')"

if [ -z "$RUN_ID" ]; then
  notify "Build searchqa ❌" "لم يتم العثور على التشغيل" "$RELEASE_URL"
  exit 1
fi

echo "==> Waiting for run $RUN_ID"
if ! gh run watch "$RUN_ID" -R "$REPO" --exit-status; then
  notify "Build searchqa ❌" "فشل البناء — راجع السجل" \
    "https://github.com/${REPO}/actions/runs/${RUN_ID}"
  exit 1
fi

echo "==> Downloading artifact"
rm -rf "$TMP_DIR"
gh run download "$RUN_ID" -R "$REPO" -n app-debug -D "$TMP_DIR"

echo "==> Replacing release asset"
gh release upload latest "$TMP_DIR/app-debug.apk" --clobber -R "$REPO"

notify "اكتمل البناء ✅" "نسخة searchqa جاهزة (${BRANCH})" "$DOWNLOAD_URL"
echo "==> Done: $DOWNLOAD_URL"
