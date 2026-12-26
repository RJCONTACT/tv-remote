#!/bin/bash
# Looks inside the tester apps for anything that shouldn't be handed out
cd "$(dirname "$0")/../dist/tester"; bad=0
for f in *.apk; do
  apksigner verify "$f" >/dev/null 2>&1 || { echo "FAIL signature: $f"; bad=1; }
  d=$(mktemp -d); unzip -qo "$f" -d "$d"
  files=$(find "$d" -type f | grep -iE '\.(p12|jks|keystore|pem|key)$'); text=$(cat $(find "$d" -type f) | strings -n 4 | grep -iE 'donat|upi://|payee|rupee|gmail|PRIVATE KEY|192\.168\.0|Users[/\\]' | sort -u | head -5)
  [ -z "$files$text" ] && echo "ok   $f" || { echo "FAIL $f: $files $text"; bad=1; }
  rm -rf "$d"
done
[ $bad = 0 ] && echo "ALL PASSED" || echo "FAILED"
