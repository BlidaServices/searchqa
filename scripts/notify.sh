#!/usr/bin/env bash
# Send an Android notification from Termux (requires the Termux:API app).
#
# Usage:
#   scripts/notify.sh "<title>" "<content>" [url]
#
# The notification is high priority (heads-up/popup), plays the default sound
# and vibrates. If a URL is given, tapping the "تحميل APK" button opens it.

set -u

TITLE="${1:-إشعار}"
CONTENT="${2:-}"
URL="${3:-}"

if ! command -v termux-notification >/dev/null 2>&1; then
  echo "termux-notification not found: install the Termux:API package and app" >&2
  exit 1
fi

args=(
  --id searchqa-build
  --title "$TITLE"
  --content "$CONTENT"
  --priority high
  --sound
  --vibrate 400
)

if [ -n "$URL" ]; then
  args+=(--button1 "تحميل APK" --button1-action "am start -a android.intent.action.VIEW -d '$URL'")
  args+=(--action "am start -a android.intent.action.VIEW -d '$URL'")
fi

# termux-notification blocks while waiting for the Termux:API service; guard it.
timeout 60 termux-notification "${args[@]}"
