#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Idempotent apply/repair. The payload generation is trusted on enable (no trial).
set -eu
MODDIR=${0%/*}
BB=/data/adb/ksu/bin/busybox
STATE="$MODDIR/state"
. "$MODDIR/lib/runtime.sh"
rm -f "$MODDIR/.no-auto"
trust_payloads() {
 # Enabling in the app is the owner decision: no listening trial, and boot activation follows this marker.
 if [ ! -f "$MODDIR/proofs/verified-payloads.sha256" ] || ! "$BB" cmp -s "$MODDIR/payloads.sha256" "$MODDIR/proofs/verified-payloads.sha256";then
  mkdir -p "$MODDIR/proofs"
  cp "$MODDIR/payloads.sha256" "$MODDIR/proofs/verified-payloads.sha256.tmp"
  mv -f "$MODDIR/proofs/verified-payloads.sha256.tmp" "$MODDIR/proofs/verified-payloads.sha256"
  printf '{"schema":1,"source":"auto-trusted","scope":"Enabled by the user in the app; no listening test. Crash health watcher stays armed."}\n' > "$MODDIR/proofs/audio-verification.json"
 fi
}
trust_payloads
"$BB" sh "$MODDIR/boot-activate.sh" manual
"$BB" sh "$MODDIR/control.sh" status
