#!/bin/sh
# Installs the app on a Buddy over adb and pushes its provisioning files.
# Usage: scripts/deploy.sh <robot-ip> [path/to/link.json] [path/to/app-debug.apk]
# Without link.json (pass "" to give an APK path), the server address is typed on the robot.
# The robot is reachable over the network on port 5555 (user guide, chapter 2).
set -e
cd "$(dirname "$0")/.."

ROBOT="${1:?robot ip missing}"
LINK_JSON="${2:-}"
APK="${3:-app/build/outputs/apk/debug/app-debug.apk}"
PACKAGE=com.ctos.buddy
APPS_DIR=/sdcard/Configs/Applications/$PACKAGE
DOMAIN_DIR=/sdcard/Configs/Users/Default/Companion/Domain
APP_FILES=/sdcard/Android/data/$PACKAGE/files

adb connect "$ROBOT:5555"
adb -s "$ROBOT:5555" install -r "$APK"
adb -s "$ROBOT:5555" shell pm grant "$PACKAGE" android.permission.CAMERA
adb -s "$ROBOT:5555" shell pm grant "$PACKAGE" android.permission.RECORD_AUDIO
adb -s "$ROBOT:5555" shell pm grant "$PACKAGE" android.permission.WRITE_EXTERNAL_STORAGE

# link.json lives in the app's own external files dir, so no storage permission is needed.
if [ -n "$LINK_JSON" ]; then
  adb -s "$ROBOT:5555" shell mkdir -p "$APP_FILES"
  adb -s "$ROBOT:5555" push "$LINK_JSON" "$APP_FILES/link.json"
fi

# Menu entry and whitelist for LockTask mode (BuddyOS 1.4 and later), then Companion domain.
adb -s "$ROBOT:5555" shell mkdir -p "$APPS_DIR" "$DOMAIN_DIR"
adb -s "$ROBOT:5555" push deploy/buddycore-app-config.json "$APPS_DIR/config.json"
adb -s "$ROBOT:5555" push deploy/companion-domain.json "$DOMAIN_DIR/ctos-buddy.json"

echo "Done. Reboot the robot so BuddyCore reads the new configuration."
