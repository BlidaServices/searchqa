#!/usr/bin/env bash
# Trigger a build on GitHub Actions (only when explicitly requested) and notify
# the phone with the direct APK link when it finishes. No download, no install.
#
# Usage: scripts/build_and_notify.sh [repo] [branch]
# Defaults: repo=BlidaServices/searchqa, branch=current git branch

set -euo pipefail

REPO="${1:-BlidaServices/searchqa}"
BRANCH="${2:-$(git rev-parse --abbrev-ref HEAD 2>/dev/null || echo main)}"
WORKFLOW="build.yml"
DOWNLOAD_URL="https://github.com/${REPO}/releases/download/latest/app-debug.apk"

cd "$(dirname "$0")/.."
NOTIFY="scripts/notify.sh"
notify() { "$NOTIFY" "$@" || true; }

echo "==> Triggering $WORKFLOW on $REPO ($BRANCH)"
gh workflow run "$WORKFLOW" -R "$REPO" --ref "$BRANCH"
sleep 8

RUN_ID="$(gh run list -R "$REPO" --workflow "$WORKFLOW" --branch "$BRANCH" \
  --limit 1 --json databaseId -q '.[0].databaseId')"

if [ -z "$RUN_ID" ]; then
  notify "Build searchqa ❌" "لم يتم العثور على التشغيل" \
    "https://github.com/${REPO}/actions"
  exit 1
fi

echo "==> Waiting for run $RUN_ID"
if gh run watch "$RUN_ID" -R "$REPO" --exit-status >/dev/null 2>&1; then
  notify "اكتمل البناء ✅" "النسخة جاهزة — اضغط للتحميل" "$DOWNLOAD_URL"
  echo "$DOWNLOAD_URL"
else
  notify "فشل البناء ❌" "راجع السجل" "https://github.com/${REPO}/actions/runs/${RUN_ID}"
  exit 1
fi
