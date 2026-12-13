# SPDX-License-Identifier: GPL-2.0-only
# Only bundled, reviewed profile files can supply device-specific runtime behavior.
# A packaged module names the phone and firmware it was built for. Model and build must match
# exactly, so a copied module or a firmware update never activates payloads for another device.
# Recovery and read-only commands still run on a mismatching phone so stock can always be restored.
case "${1:-}" in rollback|rollback-trial|rollback-health|status|restore|scan-restore|remove|finish-remove|pending) guard_active=false;; *) guard_active=true;;esac
if [ "$guard_active" = true ] && [ -f "$MODDIR/device-guard" ];then
 guard_model=;guard_build=;guard_name=
 while IFS='=' read -r guard_key guard_value;do
  case "$guard_key" in model) guard_model=$guard_value;; incremental) guard_build=$guard_value;; name) guard_name=$guard_value;;esac
 done < "$MODDIR/device-guard"
 now_model=$(getprop ro.product.model);now_build=$(getprop ro.build.version.incremental)
 if [ -z "$guard_model" ] || [ -z "$guard_build" ] || [ "$now_model" != "$guard_model" ] || [ "$now_build" != "$guard_build" ];then
  fail "this module is for $guard_name ($guard_model, firmware $guard_build); this phone is $now_model, firmware $now_build"
 fi
fi
DEVICE_PROFILE=$(cat "$MODDIR/device-profile")
case "$DEVICE_PROFILE" in ''|*[!a-z0-9-]*) fail 'invalid device profile';;esac
[ -f "$MODDIR/profiles/$DEVICE_PROFILE.sh" ] || fail 'unsupported device profile'
# shellcheck source=/dev/null
. "$MODDIR/profiles/$DEVICE_PROFILE.sh"
for hook in profile_target_allowed profile_payload_allowed profile_managed_properties profile_apply_properties profile_hal_ready;do
 command -v "$hook" >/dev/null 2>&1 || fail "device backend is missing $hook"
done
