#!/bin/bash
# Builds the apps for outside testers: dist/TV-Remote-Test.zip holds the phone app, both TV apps and the guide, nothing else.
set -e
cd "$(dirname "$0")/.."
bash build.sh >/dev/null
rm -rf dist/tester; mkdir -p dist/tester
cp dist/TV-Remote-Phone.apk "dist/tester/1 Phone - TV Remote.apk"
cp dist/TV-Remote-TV-Play.apk "dist/tester/2A TV - Android 13 or newer.apk"
cp dist/TV-Remote-TV.apk "dist/tester/2B TV - Android 12 or older.apk"
sed 's/\r*$/\r/' release/tester-guide.txt > "dist/tester/Start here.txt"
python3 - <<'PY'
import os, zipfile
with zipfile.ZipFile('dist/TV-Remote-Test.zip', 'w', zipfile.ZIP_DEFLATED) as z:
    for f in sorted(os.listdir('dist/tester')): z.write('dist/tester/' + f, 'TV Remote Test/' + f)
PY
bash test/tester.sh
