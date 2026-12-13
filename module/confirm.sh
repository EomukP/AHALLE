#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Record that the user listened to the exact active payload generation, then keep it.
#   confirm.sh heard   - during an armed trial with Adaptive/Lossless audio streaming
#   confirm.sh revoke  - drop the proof and restore stock (no automatic boot activation)
#   confirm.sh show    - print the recorded proof, if any
# The proof binds payloads.sha256; a different payload generation needs a fresh trial.
set -eu
MODDIR=${0%/*}
BB=/data/adb/ksu/bin/busybox
STATE="$MODDIR/state"
PROOF="$MODDIR/proofs/verified-payloads.sha256"
EVIDENCE="$MODDIR/proofs/audio-verification.json"
log() { echo "ahalle: $*"; }
fail() { log "$*" >&2; exit 1; }
[ "$(id -u)" = 0 ] || fail 'root required'
[ -x "$BB" ] || fail 'KernelSU busybox unavailable'

case "${1:-}" in
 heard)
  [ -f "$STATE/active" ] || fail 'not active; run apply.sh and listen first'
  [ -f "$STATE/armed" ] || [ -f "$PROOF" ] || fail 'no armed trial; run apply.sh and listen first'
  [ ! -e "$STATE/experiment-unverified" ] || fail 'a device experiment is active; it cannot be confirmed here'
  # Re-verify the mounted APK/native/HAL hashes before trusting what is playing.
  "$BB" sh "$MODDIR/control.sh" status >/dev/null || fail 'active payload verification failed'
  status=$("$BB" sh "$MODDIR/status.sh") || fail 'status tool failed'
  echo "$status" | grep -q '"stream_started":true' || fail 'no audio stream; play music through the headphones, then retry'
  codec=$(echo "$status" | grep -o '"name":"[^"]*"' | head -n 1 | cut -d'"' -f4)
  case "$codec" in
   'aptX Adaptive'|'aptX Lossless'|'aptX Lossless (selection)') ;;
   *) fail "streaming codec is '${codec:-unknown}', not aptX Adaptive/Lossless";;
  esac
  device=$(echo "$status" | grep -o '"device":"[^"]*"' | head -n 1 | cut -d'"' -f4)
  mkdir -p "$MODDIR/proofs"
  payloads=$("$BB" sha256sum "$MODDIR/payloads.sha256");payloads=${payloads%% *}
  printf '{"schema":1,"confirmed_at":"%s","boot_id":"%s","device":"%s","codec":"%s","payloads_sha256":"%s","scope":"user listening confirmation during an armed trial; not a bit-perfect or long-term stability test"}\n' \
   "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$(cat /proc/sys/kernel/random/boot_id)" "$device" "$codec" "$payloads" > "$EVIDENCE.tmp"
  cp "$MODDIR/payloads.sha256" "$PROOF.tmp"
  mv -f "$EVIDENCE.tmp" "$EVIDENCE"
  mv -f "$PROOF.tmp" "$PROOF"
  # Disarm the trial watchdog for this session and start the crash health watcher.
  "$BB" sh "$MODDIR/control.sh" keep-verified || {
   rm -f "$PROOF" "$EVIDENCE"
   fail 'keep-verified failed; proof removed, trial rollback remains in effect'
  }
  log "confirmed $codec on ${device:-unknown device}; this payload now activates automatically after boot"
  ;;
 revoke)
  rm -f "$PROOF" "$EVIDENCE"
  "$BB" sh "$MODDIR/control.sh" rollback
  log 'proof removed; stock restored and automatic boot activation disabled'
  ;;
 show)
  if [ -f "$PROOF" ] && "$BB" cmp -s "$MODDIR/payloads.sha256" "$PROOF";then
   cat "$EVIDENCE" 2>/dev/null || log 'proof present (no evidence record)'
  else
   log 'no proof for the installed payloads; boot activation is off'
  fi
  ;;
 *) fail 'usage: confirm.sh heard|revoke|show';;
esac
