#!/usr/bin/env bash
# Resets a debug build of Setry to first run (signed out, onboarding shown again)
# while keeping its Firebase App Check debug token, so the token registered in the
# Firebase Console keeps working.
#
# Usage: scripts/reset-dev-app.sh [-s <device serial>] [package]
#   package defaults to com.dps.setry.dev. Works only on debuggable builds (uses run-as).

set -euo pipefail

ADB=(adb)
if [[ "${1:-}" == "-s" ]]; then
  ADB+=(-s "$2")
  shift 2
fi
PKG="${1:-com.dps.setry.dev}"

fail() { echo "error: $*" >&2; exit 1; }

"${ADB[@]}" get-state >/dev/null 2>&1 || fail "no device connected (or several: pass -s <serial>)"
"${ADB[@]}" shell pm path "$PKG" >/dev/null 2>&1 || fail "$PKG is not installed"
"${ADB[@]}" shell run-as "$PKG" true >/dev/null 2>&1 || fail "$PKG is not debuggable, run-as is not allowed"

# The debug provider keeps its secret in shared_prefs/com.google.firebase.appcheck.debug.store.<id>.xml
TOKEN_FILE="$("${ADB[@]}" shell run-as "$PKG" ls shared_prefs 2>/dev/null \
  | tr -d '\r' | grep '^com\.google\.firebase\.appcheck\.debug\.store\..*\.xml$' | head -n 1 || true)"

SAVED=""
if [[ -n "$TOKEN_FILE" ]]; then
  SAVED="$("${ADB[@]}" exec-out run-as "$PKG" cat "shared_prefs/$TOKEN_FILE")"
  grep -q 'DEBUG_SECRET' <<<"$SAVED" || fail "unexpected content in $TOKEN_FILE, nothing was cleared"
else
  echo "warning: no App Check debug token found; the app will create a new one after the reset" >&2
fi

"${ADB[@]}" shell am force-stop "$PKG"
"${ADB[@]}" shell pm clear "$PKG" >/dev/null
echo "Cleared app data of $PKG"

if [[ -n "$SAVED" ]]; then
  "${ADB[@]}" shell run-as "$PKG" mkdir -p shared_prefs
  printf '%s\n' "$SAVED" | "${ADB[@]}" exec-in run-as "$PKG" sh -c "cat > 'shared_prefs/$TOKEN_FILE'"
  # The write can finish a moment after exec-in returns, so check a few times.
  RESTORED=""
  for _ in 1 2 3 4 5; do
    RESTORED="$("${ADB[@]}" exec-out run-as "$PKG" cat "shared_prefs/$TOKEN_FILE" 2>/dev/null || true)"
    [[ "$RESTORED" == "$SAVED"* ]] && break
    sleep 0.5
  done
  [[ "$RESTORED" == "$SAVED"* ]] || fail "could not restore the App Check debug token; register the new one from logcat"
  TOKEN="$(sed -n 's/.*DEBUG_SECRET">\([^<]*\)<.*/\1/p' <<<"$SAVED")"
  echo "Kept App Check debug token ${TOKEN:0:8}…"
fi

echo "Done. Open the app to start from the first run."
