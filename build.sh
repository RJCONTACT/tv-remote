#!/bin/bash
# Builds on Ubuntu, into dist/:
#   TV-Remote-Phone.apk + .aab     the phone app: .apk to install directly, .aab to upload to Google Play
#   TV-Remote-TV-Play.apk + .aab   the TV app for Google Play, without the debugging connection
#   TV-Remote-TV.apk               the TV app with full control, installed directly
# Needs: apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 openjdk-17-jdk-headless unzip
#   sdk/framework-res.apk   from Android 7 or later (adb pull /system/framework/framework-res.apk), for the full TV app
#   sdk/dl/                 platform-36_r02.zip and build-tools_r36_linux.zip from dl.google.com/android/repository,
#                           bundletool-all-1.18.3.jar from github.com/google/bundletool/releases
set -e
cd "$(dirname "$0")"; mkdir -p dist
[ -f signing.p12 ] || keytool -genkeypair -keystore signing.p12 -storetype PKCS12 -storepass tvremote -alias k -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=TV Remote"

# Google's tools, unpacked on the Linux side because that is much faster
S=~/.cache/tv-remote-sdk/36
if [ ! -f $S/ok ]; then
  mkdir -p $S
  unzip -qoj sdk/dl/platform-36_r02.zip '*/android.jar' -d $S
  unzip -qoj sdk/dl/build-tools_r36_linux.zip '*/aapt2' '*/lib/d8.jar' -d $S
  cp sdk/dl/bundletool-all-1.18.3.jar $S/bundletool.jar; chmod +x $S/aapt2; touch $S/ok
fi

compile() {   # android.jar, output folder, source folders...
  local jar=$1 out=$2; shift 2
  javac -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath $jar -d "$out" $(find "$@" -name '*.java') 2>"$out.log" || { cat "$out.log"; return 1; }
}
make_play() {   # folder, finished name, manifest, source folders...
  local dir=$1 name=$2 m=$3 b; shift 3; b=$(mktemp -d); mkdir -p $b/cls $b/m/manifest $b/m/dex
  compile $S/android.jar $b/cls "$@"
  java -cp $S/d8.jar com.android.tools.r8.D8 --release --min-api 26 --lib $S/android.jar --output $b/m/dex $(find $b/cls -name '*.class')
  $S/aapt2 compile --dir $dir/res -o $b/res.zip
  $S/aapt2 link --proto-format -I $S/android.jar --manifest $m $([ -d $dir/assets ] && echo -A $dir/assets) -o $b/p.zip $b/res.zip
  unzip -qo $b/p.zip -d $b/m; mv $b/m/AndroidManifest.xml $b/m/manifest/
  ( cd $b/m; jar cMf ../base.zip * )
  java -jar $S/bundletool.jar build-bundle --modules=$b/base.zip --output=$b/a.aab
  jarsigner -keystore signing.p12 -storepass tvremote -sigalg SHA256withRSA -digestalg SHA-256 $b/a.aab k >/dev/null
  java -jar $S/bundletool.jar build-apks --mode=universal --aapt2=$S/aapt2 --bundle=$b/a.aab --output=$b/a.apks --ks=signing.p12 --ks-pass=pass:tvremote --ks-key-alias=k >/dev/null
  unzip -qoj $b/a.apks universal.apk -d $b
  cp $b/a.aab dist/$name.aab; cp $b/universal.apk dist/$name.apk; rm -rf $b
}
make_full() {
  local J=/usr/lib/android-sdk/platforms/android-23/android.jar b; b=$(mktemp -d); mkdir -p $b/cls
  compile $J $b/cls tv/src tv/full
  dalvik-exchange --dex --min-sdk-version=26 --output=$b/classes.dex $b/cls
  aapt package -f -M tv/AndroidManifest.xml -S tv/res -I sdk/framework-res.apk -0 arsc -F $b/u.apk
  ( cd $b; aapt add u.apk classes.dex >/dev/null ); zipalign -f -p 4 $b/u.apk $b/a.apk
  apksigner sign --ks signing.p12 --ks-pass pass:tvremote --out dist/TV-Remote-TV.apk $b/a.apk; rm -rf $b
}
make_play phone TV-Remote-Phone phone/AndroidManifest.xml phone/src & a=$!
make_play tv TV-Remote-TV-Play tv/play/AndroidManifest.xml tv/src tv/play & c=$!
make_full & b=$!
wait $a; wait $b; wait $c
rm -f dist/*.idsig
ls -l dist/*.apk dist/*.aab
