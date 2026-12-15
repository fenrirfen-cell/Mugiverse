#!/usr/bin/env bash
# Sets the private test Worker's secrets. Run by Jose on his own computer, after approval,
# from community-server/ with Wrangler logged in to his free Cloudflare account.
# Nothing is written to disk; values go straight to Cloudflare. The owner claim code is shown
# ONCE on screen: write it down offline (it becomes the owner's first invite and claim code).
set -euo pipefail
ENV="${1:-test}"
command -v openssl >/dev/null || { echo "openssl is required"; exit 1; }

put() { printf '%s' "$2" | npx wrangler secret put "$1" --env "$ENV" >/dev/null && echo "set $1"; }

put RECOVERY_PEPPER "$(openssl rand -hex 32)"
put AUDIT_KEYS "{\"k1\":\"$(openssl rand -hex 48)\"}"
put AUDIT_KEY_ID "k1"
CLAIM="$(openssl rand -base64 24 | tr -d '/+=' | cut -c1-24)"
put OWNER_CLAIM_HASH "$(printf '%s' "$CLAIM" | openssl dgst -sha256 -hex | awk '{print $NF}')"
# Cloudflare's public "always passes" test secret: test environment only, fictional users only.
put TURNSTILE_SECRET "1x0000000000000000000000000000000AA"
echo
echo "Owner claim code (shown once, keep it offline): $CLAIM"
unset CLAIM
