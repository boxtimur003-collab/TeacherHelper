#!/usr/bin/env bash
# Lab-only: install exact official packages on one disposable AOSP emulator; never launch.
set -euo pipefail
export LC_ALL=C
SERIAL=emulator-5554
AVD=teacherdeltaofflineqa
PKG=ru.teacher.helper
PROOF=delta-native-proof
BASE_NUMBER="${1:?expected base 62 or 63}"
case "$BASE_NUMBER" in
  62) OLD_SHA=c13fa5e9bbe1e5737475701077b36f59e3a49452150d89f885a71a530f05a0ed;;
  63) OLD_SHA=54b03652ec7dbbe3dd208a92f7f342b43f7972e5fcdf80b15e29c10f598718e2;;
  *) exit 2;;
esac
BASE=delta-input/base.apk
NEW=delta-input/reconstructed-build64.apk
NEW_SHA=1ba99d6b3b14376efe1dfe1f0616ef1d948c0fda8807609538944ed7ace66f8c
mkdir -p "$PROOF"
a() { adb -s "$SERIAL" "$@"; }
clean() { tr -d '\r'; }
a wait-for-device
for i in $(seq 1 120); do
    if [[ "$(a shell getprop sys.boot_completed | clean)" == 1 ]]; then break; fi
    sleep 3
done
[[ "$(a shell getprop sys.boot_completed | clean)" == 1 ]]
[[ "$(adb devices | awk 'NR>1 && NF>=2 {print $1" "$2}')" == "$SERIAL device" ]]
[[ "$(a emu avd name | clean | head -n1)" == "$AVD" ]]
[[ "$(a shell getprop ro.kernel.qemu | clean)" == 1 ]]
[[ "$(a shell getprop ro.build.version.sdk | clean)" == 34 ]]
[[ "$(a shell getprop ro.debuggable | clean)" == 1 ]]
[[ "$(a shell am get-current-user | clean)" == 0 ]]
# The disposable emulator is offline before the first app install.
a shell input keyevent 82
a shell cmd connectivity airplane-mode enable
a shell svc wifi disable
a shell svc data disable
a root
a wait-for-device
[[ "$(a shell id -u | clean)" == 0 ]]
[[ "$(a emu avd name | clean | head -n1)" == "$AVD" ]]
# Additional lab-emulator-only fail-closed egress rules. Never change host firewall.
a shell iptables -I OUTPUT 1 '!' -o lo -j DROP
a shell ip6tables -I OUTPUT 1 '!' -o lo -j DROP
offline() {
    [[ "$(a shell settings get global airplane_mode_on | clean)" == 1 ]]
    [[ "$(a shell settings get global wifi_on | clean)" == 0 ]]
    [[ "$(a shell settings get global mobile_data | clean)" == 0 ]]
    for table in iptables ip6tables; do
        a shell "$table" -C OUTPUT '!' -o lo -j DROP
        first="$(a shell "$table" -S OUTPUT | clean | grep '^-A OUTPUT ' | sed -n '1p')"
        [[ "$first" == "-A OUTPUT ! -o lo -j DROP" ]]
    done
    # Fresh AOSP image, no Play Services or configured accounts.
    [[ -z "$(a shell pm list packages com.google.android.gms | clean)" ]]
    account_counts="$(a shell dumpsys account | clean | grep -E '^[[:space:]]*Accounts: [0-9]+')"
    [[ -n "$account_counts" ]] && ! grep -Eq 'Accounts: [1-9][0-9]*' <<< "$account_counts"
    {
        printf 'airplane_mode_on=%s wifi_on=%s mobile_data=%s\n' "$(a shell settings get global airplane_mode_on | clean)" "$(a shell settings get global wifi_on | clean)" "$(a shell settings get global mobile_data | clean)"
        a shell iptables -S OUTPUT | clean | grep '^-A OUTPUT ' | sed -n '1p'
        a shell ip6tables -S OUTPUT | clean | grep '^-A OUTPUT ' | sed -n '1p'
        printf '%s\n' "$account_counts"
    } >> "$PROOF/offline-checks.txt"
}
offline
printf 'Offline gates: AOSP API34, dedicated emulator, root, no Google Play Services/accounts, airplane on, Wi-Fi/data off, IPv4/IPv6 first OUTPUT rules DROP non-loopback.\n' | tee "$PROOF/offline-gates.txt"
[[ -z "$(a shell pm list packages "$PKG" | clean)" ]]
# Establish that Android's process-start event buffer is readable before clearing.
a logcat -b events -d > "$PROOF/events-private.tmp"
count="$(grep -c 'am_proc_start' "$PROOF/events-private.tmp" || true)"
rm -f "$PROOF/events-private.tmp"
[[ "$count" =~ ^[0-9]+$ ]] && ((count > 0))
printf 'Observed %s emulator system process-start events before clearing the buffer.\n' "$count" >> "$PROOF/offline-gates.txt"
a logcat -b events -c
never_started() {
    processlist="$(a shell ps -A -o NAME | clean)"
    if grep -Eq '^ru\.teacher\.helper(:.*)?$' <<< "$processlist"; then
        echo 'Target process unexpectedly running; STOP.' >&2; return 1
    fi
    a logcat -b events -d > "$PROOF/events-private.tmp"
    grep 'am_proc_start' "$PROOF/events-private.tmp" | grep -F "$PKG" > "$PROOF/target-process-start-events.txt" || true
    rm -f "$PROOF/events-private.tmp"
    if [[ -s "$PROOF/target-process-start-events.txt" ]]; then
        echo 'Target process unexpectedly started; STOP.' >&2; return 1
    fi
}
never_started
verify_package() {
    expected_version="$1"
    expected_sha="$2"
    tag="$3"
    offline
    never_started
    a shell dumpsys package "$PKG" | clean | grep -E '^[[:space:]]*(versionCode=|versionName=|dataDir=|userId=|appId=|User 0:)' > "$PROOF/$tag-package.txt"
    grep -Eq "^[[:space:]]*versionCode=$expected_version([[:space:]]|$)" "$PROOF/$tag-package.txt"
    grep -Eq "^[[:space:]]*versionName=1\.0\.$expected_version$" "$PROOF/$tag-package.txt"
    grep -Eq '^[[:space:]]*User 0: .*stopped=true' "$PROOF/$tag-package.txt"
    row="$(a shell pm list packages -U --user 0 "$PKG" | clean)"
    [[ "$row" =~ ^package:ru\.teacher\.helper[[:space:]]uid:([0-9]+)$ ]]
    uid="$(sed -E 's/^package:ru\.teacher\.helper uid:([0-9]+)$/\1/' <<< "$row")"
    [[ "$uid" =~ ^[0-9]+$ ]] && ((uid >= 10000))
    printf '%s\n' "$uid" > "$PROOF/$tag-uid.txt"
    pathrow="$(a shell pm path "$PKG" | clean)"
    [[ "$pathrow" == package:/data/app/*/base.apk ]]
    [[ "$(printf '%s\n' "$pathrow" | wc -l)" == 1 ]]
    apkpath="$(sed 's/^package://' <<< "$pathrow")"
    [[ "$apkpath" != *[[:space:]]* && "$apkpath" == /data/app/*/base.apk ]]
    hash="$(a shell sha256sum "$apkpath" | clean | awk '{print $1}')"
    [[ "$hash" == "$expected_sha" ]]
    printf '%s %s\n' "$hash" "$apkpath" | tee "$PROOF/$tag-installed-sha.txt"
    data="$(sed -n 's/^[[:space:]]*dataDir=//p' "$PROOF/$tag-package.txt" | head -n1)"
    [[ "$data" == "/data/user/0/$PKG" ]]
    [[ "$(a shell stat -c '%u:%g' "$data" | clean)" == "$uid:$uid" ]]
    printf 'versionCode=%s uid=%s stopped=true hash=%s\n' "$expected_version" "$uid" "$hash" | tee -a "$PROOF/verification.txt"
}
# No Activity, Service or instrumentation invocation. Normal Android package installation.
a install --no-streaming "$BASE" | tee "$PROOF/install-base.log"
grep -Fx 'Success' "$PROOF/install-base.log"
verify_package "$BASE_NUMBER" "$OLD_SHA" base
# Seed only two fixed synthetic files in the newly installed/stopped package sandbox.
DATA="/data/user/0/$PKG"
PREFS="$DATA/shared_prefs"
BASE_UID="$(cat "$PROOF/base-uid.txt")"
a shell "test -d '$DATA' && test ! -L '$DATA' && test ! -L '$PREFS'"
a shell "mkdir -p '$PREFS' && test -d '$PREFS' && test ! -e '$PREFS/p.xml' && test ! -L '$PREFS/p.xml' && test ! -e '$PREFS/exam_progress_v1.xml' && test ! -L '$PREFS/exam_progress_v1.xml'"
printf '%s' '<?xml version="1.0" encoding="utf-8" standalone="yes"?><map><string name="theme">dark</string><string name="wallpaper">plain</string><boolean name="motion" value="false"/><boolean name="auto" value="false"/></map>' > "$PROOF/seed-p.xml"
printf '%s' '<?xml version="1.0" encoding="utf-8" standalone="yes"?><map><set name="study"><string>study-c-y-i-ege-0</string><string>study-c-y-i-ege-1</string></set></map>' > "$PROOF/seed-exam_progress_v1.xml"
a shell "cat > '$PREFS/p.xml'" < "$PROOF/seed-p.xml"
a shell "cat > '$PREFS/exam_progress_v1.xml'" < "$PROOF/seed-exam_progress_v1.xml"
a shell "chown '$BASE_UID:$BASE_UID' '$PREFS' '$PREFS/p.xml' '$PREFS/exam_progress_v1.xml' && chmod 700 '$PREFS' && chmod 600 '$PREFS/p.xml' '$PREFS/exam_progress_v1.xml' && restorecon -RF '$PREFS'"
verify_prefs() {
    tag="$1"
    for name in p.xml exam_progress_v1.xml; do
        a shell "test -f '$PREFS/$name' && test ! -L '$PREFS/$name'"
        [[ "$(a shell stat -c '%u:%g' "$PREFS/$name" | clean)" == "$BASE_UID:$BASE_UID" ]]
        a exec-out cat "$PREFS/$name" > "$PROOF/$tag-$name"
        cmp "$PROOF/seed-$name" "$PROOF/$tag-$name"
    done
    a shell ls -ldZ "$DATA" "$PREFS" "$PREFS/p.xml" "$PREFS/exam_progress_v1.xml" | clean > "$PROOF/$tag-prefs-owner-context.txt"
}
verify_prefs base
offline
never_started
# Normal in-place signed update; no -d, uninstall, clear, app launch or data recreation.
a install -r --no-streaming "$NEW" | tee "$PROOF/upgrade64.log"
grep -Fx 'Success' "$PROOF/upgrade64.log"
verify_package 64 "$NEW_SHA" b64
cmp "$PROOF/base-uid.txt" "$PROOF/b64-uid.txt"
verify_prefs b64
cmp "$PROOF/base-p.xml" "$PROOF/b64-p.xml"
cmp "$PROOF/base-exam_progress_v1.xml" "$PROOF/b64-exam_progress_v1.xml"
offline
never_started
sha256sum "$PROOF/"seed-*.xml "$PROOF/base-"*.xml "$PROOF/b64-"*.xml > "$PROOF/prefs-sha256.txt"
printf 'PASS exact signed previous build -> reconstructed build64 in-place Android install; same package UID and stopped state; exact installed APK hash; both synthetic settings/progress files unchanged; target never started, offline gates maintained.\n' | tee -a "$PROOF/verification.txt"
