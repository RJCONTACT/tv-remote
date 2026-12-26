#!/bin/bash
# Checks the finished files: signer, Android versions, contents, and Google's own bundle validator
cd "$(dirname "$0")/../dist"; S=~/.cache/tv-remote-sdk/36; bad=0
want=$(keytool -list -v -keystore ../signing.p12 -storepass tvremote 2>/dev/null | grep 'SHA256:' | tr -d ' :\t' | sed 's/SHA256//' | tr A-F a-f)
is() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: $2, wanted $3"; bad=1; fi; }
for f in TV-Remote-Phone TV-Remote-TV-Play TV-Remote-TV; do
  is "$f signed with our key" "$(apksigner verify --print-certs $f.apk 2>/dev/null | grep -m1 'SHA-256 digest' | grep -oE '[0-9a-f]{64}')" "$want"
done
t() { $S/aapt2 dump badging $1 | grep -oE "$2:'[0-9]+'" | grep -oE '[0-9]+'; }
is "phone targets Android 16" "$(t TV-Remote-Phone.apk targetSdkVersion)" 36
is "TV targets Android 14" "$(t TV-Remote-TV-Play.apk targetSdkVersion)" 34
for f in TV-Remote-Phone TV-Remote-TV-Play; do
  java -jar $S/bundletool.jar validate --bundle=$f.aab >/dev/null 2>/tmp/v.$$ && is "$f.aab valid" yes yes || { cat /tmp/v.$$; is "$f.aab valid" no yes; }
  is "$f.aab signed" "$(jarsigner -verify $f.aab 2>&1 | grep -c 'jar verified')" 1
done
rm -f /tmp/v.$$
is "phone screen included" "$(unzip -p TV-Remote-Phone.apk assets/remote.html | cmp - ../phone/assets/remote.html && echo same)" same
[ $bad = 0 ] && echo "ALL PASSED" || echo "FAILED"
