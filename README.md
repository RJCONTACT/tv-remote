# TV Remote

Use an Android phone as a pointer, D-pad, swipe and keyboard remote for an Android TV. Private while it's being prepared for the Play Store.

A personal side project by Rishik Jha, designed and built with AI (Claude). The TV version of [PC Remote](https://github.com/RJCONTACT/pc-remote).

## What's here

- `phone/`: the phone app (Android 8 or later). The screen is one HTML file, `phone/assets/remote.html`.
- `tv/`: the TV app. It receives messages from the paired phone and presses the TV's buttons. `tv/src` is shared, `tv/full` adds full control, and `tv/play` is the Google Play version without it.
- `test/`: checks for the connection, pointer, scrolling and phone screens.
- `release/`: the Play Store checklist and a draft privacy policy.
- `icon.py`: draws the icons and the TV banner.

## How it works

- The phone finds the TV on the home network and pairs with an 8-character code. Messages after that are encrypted.
- **Full control:** the TV app uses the TV's own debugging connection to press real keys. You allow it once on the TV.
- **Limited control:** without debugging, it falls back to Android's accessibility service. Some apps don't respond.

## Build

On Ubuntu. `build.sh` lists the three files from Google to put in `sdk/dl/` first.

```sh
sudo apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 openjdk-17-jdk-headless unzip
mkdir -p sdk && adb pull /system/framework/framework-res.apk sdk/
bash build.sh
```

This writes the apps to `dist/`: `.apk` files to install directly and `.aab` files for Google Play. Without a `signing.p12`, the first build makes a new one, and apps signed with it won't install over the current ones.

## Not done yet

- The design follows Google's Material 3 Expressive and Android TV guidelines. Icons are Material Symbols (Apache 2.0).
- `release/tester.sh` packs both apps and a guide for outside testers.
- The full version has only been used on one TV (Android 9). The Play version hasn't controlled a TV yet.
- The rest is in `release/PLAY-STORE.md`.
