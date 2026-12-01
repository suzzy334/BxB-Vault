#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

FAIL=0

echo "=== BxB Offline, Enterprise Isolation & Hygiene Verification ==="

# 1. Verify ALL merged manifests across flavors/variants contain zero forbidden permissions/components
MANIFESTS=$(find app/build/intermediates/merged_manifests core-*/build/intermediates feature-*/build/intermediates -name "AndroidManifest.xml" 2>/dev/null || true)
if [[ -z "$MANIFESTS" ]]; then
  echo "[FAIL] No merged manifests found. Run assemble/build tasks before verify_offline.sh."
  FAIL=1
else
  FORBIDDEN_PERMS=(
    "android.permission.INTERNET"
    "android.permission.ACCESS_NETWORK_STATE"
    "android.permission.ACCESS_WIFI_STATE"
    "com.google.android.gms.permission.AD_ID"
    "android.permission.READ_SMS"
    "android.permission.RECEIVE_SMS"
    "android.permission.CALL_PHONE"
    "android.permission.BIND_ACCESSIBILITY_SERVICE"
  )
  FORBIDDEN_COMPONENTS=(
    "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery"
    "com.google.android.datatransport.runtime.scheduling.jobscheduling.JobInfoSchedulerService"
    "com.google.android.datatransport.runtime.scheduling.jobscheduling.AlarmManagerSchedulerBroadcastReceiver"
    "com.google.firebase.analytics"
    "com.google.firebase.crashlytics"
    "com.google.android.gms.ads"
  )
  while IFS= read -r m; do
    [[ -z "$m" ]] && continue
    echo "Checking manifest: $m"
    for p in "${FORBIDDEN_PERMS[@]}"; do
      if grep -q "$p" "$m"; then
        echo "[FAIL] Forbidden permission found in $m: $p"
        FAIL=1
      fi
    done
    for c in "${FORBIDDEN_COMPONENTS[@]}"; do
      if grep -q "$c" "$m"; then
        echo "[FAIL] Forbidden telemetry/ad component in $m: $c"
        FAIL=1
      fi
    done
    if [[ "$m" == *"enterprise"* ]] && grep -q "com.android.billingclient" "$m"; then
      echo "[FAIL] Enterprise manifest contains Play Billing reference: $m"
      FAIL=1
    fi
  done <<< "$MANIFESTS"
fi

# 2. Check ALL built flavor APKs via aapt2 (consumer + enterprise)
SDK_DIR=""
if [[ -f local.properties ]]; then
  SDK_DIR=$(grep "^sdk.dir=" local.properties | cut -d= -f2- || true)
fi
SDK_DIR="${ANDROID_HOME:-$SDK_DIR}"
AAPT2=""
if [[ -n "$SDK_DIR" && -d "$SDK_DIR/build-tools" ]]; then
  AAPT2=$(find "$SDK_DIR/build-tools" -name "aapt2" 2>/dev/null | sort -V | tail -n 1 || true)
fi

APKS=$(find app/build/outputs/apk/consumer app/build/outputs/apk/enterprise -name "*.apk" 2>/dev/null || true)
if [[ -n "$APKS" && -n "$AAPT2" ]]; then
  while IFS= read -r apk; do
    [[ -z "$apk" ]] && continue
    echo "Checking APK via aapt2: $apk"
    PERMS_OUT=$("$AAPT2" dump permissions "$apk" 2>/dev/null || true)
    for p in "INTERNET" "ACCESS_NETWORK_STATE" "ACCESS_WIFI_STATE" "AD_ID"; do
      if echo "$PERMS_OUT" | grep -q "name='.*$p'"; then
        echo "[FAIL] APK $apk declares forbidden permission: $p"
        FAIL=1
      fi
    done
    if [[ "$apk" == *"enterprise"* ]]; then
      if unzip -p "$apk" classes*.dex 2>/dev/null | strings | grep -q "com/android/billingclient"; then
        echo "[FAIL] Enterprise APK bundles com.android.billingclient classes: $apk"
        FAIL=1
      fi
    fi
  done <<< "$APKS"
fi

# 3. Scan source & assets across ALL modules for prohibited URLs or Firebase/Ads symbols
DISALLOWED_URLS=$(grep -rnE "https?://" app/src core-*/src feature-*/src --exclude-dir=build \
  | grep -vE "schemas\.android\.com|www\.w3\.org|ns\.adobe\.com|oasis-open\.org|Example|example\.com" || true)
if [[ -n "$DISALLOWED_URLS" ]]; then
  echo "[FAIL] Disallowed URL(s) in module sources:"
  echo "$DISALLOWED_URLS"
  FAIL=1
fi

FIREBASE_TELEMETRY=$(grep -rniE "FirebaseAnalytics|FirebaseCrashlytics|FirebaseMessaging|com\.google\.android\.gms\.ads" app/src core-*/src feature-*/src || true)
if [[ -n "$FIREBASE_TELEMETRY" ]]; then
  echo "[FAIL] Prohibited Firebase/Ads SDK usage in module sources:"
  echo "$FIREBASE_TELEMETRY"
  FAIL=1
fi

# 4. Scan all modules & docs for prohibited copy, legacy names, or personal machine paths (skip binary images/external design-reference)
INVARIANT_HITS=$(grep -rniIE --exclude-dir=design-reference "unretrievable|CardVault|VaultXam|/Users/" app/src core-*/src feature-*/src docs README.md THIRD_PARTY_LICENSES.md DATA_LICENSES.md 2>/dev/null || true)
if [[ -n "$INVARIANT_HITS" ]]; then
  echo "[FAIL] Prohibited phrase, legacy name, or personal path found:"
  echo "$INVARIANT_HITS"
  FAIL=1
fi

if [[ "$FAIL" -ne 0 ]]; then
  echo "=== Offline Verification FAILED ==="
  exit 1
fi

echo "=== Offline Verification PASSED ==="
