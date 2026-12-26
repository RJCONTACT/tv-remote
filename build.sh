#!/bin/bash
# Builds dist/TV-Remote-Phone.apk and dist/TV-Remote-TV.apk on Ubuntu. Needs:
# sdk/framework-res.apk from Android 7 or later (adb pull /system/framework/framework-res.apk), as Ubuntu's Android 6 one
# doesn't know the gesture setting, and: apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 openjdk-17-jdk-headless
set -e
cd "$(dirname "$0")"; mkdir -p dist
J=/usr/lib/android-sdk/platforms/android-23/android.jar
[ -f signing.p12 ] || keytool -genkeypair -keystore signing.p12 -storetype PKCS12 -storepass tvremote -alias k -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=TV Remote"
make_apk() {   # folder, finished file
  local b=build/$1 assets= res=$J; [ "$1" = tv ] && res=sdk/framework-res.apk; rm -rf "$b"; mkdir -p "$b/cls"
  [ -d "$1/assets" ] && assets="-A $1/assets"
  javac -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath $J -d "$b/cls" $(find "$1/src" -name '*.java') 2>&1 | grep -v -e '^warning' -e '^Note' -e 'warnings$' || true
  dalvik-exchange --dex --min-sdk-version=26 --output="$b/classes.dex" "$b/cls"
  aapt package -f -M "$1/AndroidManifest.xml" -S "$1/res" $assets -I "$res" -0 arsc -F "$b/u.apk"
  ( cd "$b"; aapt add u.apk classes.dex >/dev/null ); zipalign -f -p 4 "$b/u.apk" "$b/a.apk"
  apksigner sign --ks signing.p12 --ks-pass pass:tvremote --out "dist/$2" "$b/a.apk"
}
make_apk phone TV-Remote-Phone.apk & a=$!
make_apk tv TV-Remote-TV.apk & b=$!
wait $a; wait $b
ls -l dist/*.apk
