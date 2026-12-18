#!/usr/bin/env bash
# Grants or removes Split Pay PRO for one account by hand, for testing before real purchases
# exist (Phase 7e). Writes a MANUAL row in the entitlements table; RevenueCat rows are not touched.
#
# Usage: DATABASE_URL=postgresql://... scripts/set-pro.sh <username> on|off|status
#   DATABASE_URL is the dev Postgres connection string (the one behind the Worker's Hyperdrive).
#   Needs psql. Never point it at production.

set -euo pipefail

fail() { echo "error: $*" >&2; exit 1; }

[[ $# -eq 2 ]] || fail "usage: DATABASE_URL=... $0 <username> on|off|status"
USERNAME="$1"
ACTION="$2"
[[ -n "${DATABASE_URL:-}" ]] || fail "set DATABASE_URL to the dev Postgres connection string"
command -v psql >/dev/null || fail "psql is not installed"
[[ "$USERNAME" =~ ^[A-Za-z0-9._-]{1,64}$ ]] || fail "that doesn't look like a username"
USERNAME="$(printf '%s' "$USERNAME" | tr '[:upper:]' '[:lower:]')"

PSQL=(psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -X -q -v "username=$USERNAME")

FOUND="$("${PSQL[@]}" -tA <<'SQL'
SELECT count(*) FROM profiles WHERE username_normalized = :'username';
SQL
)"
[[ "$FOUND" == "1" ]] || fail "no account has the username $USERNAME"

case "$ACTION" in
  on)
    "${PSQL[@]}" <<'SQL'
INSERT INTO entitlements (user_id, entitlement_key, status, source, product_id, expires_at, updated_at)
SELECT p.user_id, 'pro', 'ACTIVE', 'MANUAL', NULL, NULL, now()
FROM profiles p WHERE p.username_normalized = :'username'
ON CONFLICT (user_id, entitlement_key) DO UPDATE
  SET status = 'ACTIVE', source = 'MANUAL', product_id = NULL, expires_at = NULL, updated_at = now()
  WHERE entitlements.source = 'MANUAL';
SQL
    ;;
  off)
    "${PSQL[@]}" <<'SQL'
UPDATE entitlements e SET status = 'EXPIRED', updated_at = now()
FROM profiles p
WHERE p.username_normalized = :'username' AND e.user_id = p.user_id
  AND e.entitlement_key = 'pro' AND e.source = 'MANUAL';
SQL
    ;;
  status) ;;
  *) fail "the action is on, off or status" ;;
esac

"${PSQL[@]}" <<'SQL'
SELECT p.username, coalesce(e.status, 'NONE') AS pro, e.source, e.expires_at
FROM profiles p
LEFT JOIN entitlements e ON e.user_id = p.user_id AND e.entitlement_key = 'pro'
WHERE p.username_normalized = :'username';
SQL
