#!/bin/bash
# Checks that the Google Play version of the TV app has no debugging code in it, and that the full version still does
cd "$(dirname "$0")/../dist"
n() { unzip -p "$1" classes.dex | strings -n 4 | grep -cE 'Injector|app_process|enabled_accessibility_services|exec:|Ltvreceiver/Adb|/Adb;' || true; }
full=$(n TV-Remote-TV.apk); play=$(n TV-Remote-TV-Play.apk)
[ "$full" -gt 0 ] && [ "$play" = 0 ] && echo "ALL PASSED (debugging code: full $full, Play $play)" || { echo "FAILED (full $full, Play $play)"; exit 1; }
aapt dump badging TV-Remote-TV-Play.apk | grep -E '^package|targetSdk|uses-permission'
aapt dump xmltree TV-Remote-TV-Play.apk AndroidManifest.xml | grep -A6 'E: queries'
