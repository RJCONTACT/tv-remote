# TV Remote

Use an Android phone as a pointer, D-pad, swipe and keyboard remote for an Android TV. Private while it's being prepared for the Play Store.

A personal side project by Rishik Jha, designed and built with AI (Claude). The TV version of [PC Remote](https://github.com/RJCONTACT/pc-remote).

## What's here

- `phone/`: the phone app (Android 8 or later). The screen is one HTML file, `phone/assets/remote.html`.
- `tv/`: the TV app. It receives messages from the paired phone and presses the TV's buttons.
- `test/`: checks for the connection, pointer, scrolling and phone screens.
- `icon.py`: draws the icons and the TV banner.

## How it works

- The phone finds the TV on the home network and pairs with an 8-character code. Messages after that are encrypted.
- **Full control:** the TV app uses the TV's own debugging connection to press real keys. You allow it once on the TV.
- **Limited control:** without debugging, it falls back to Android's accessibility service. Some apps don't respond.

## Build

On Ubuntu:

```sh
sudo apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 openjdk-17-jdk-headless
mkdir -p sdk && adb pull /system/framework/framework-res.apk sdk/
bash build.sh
```

This writes `dist/TV-Remote-Phone.apk` and `dist/TV-Remote-TV.apk`. Without a `signing.p12`, the first build makes a new one, and apps signed with it won't install over the current ones.

## Not done yet

- **Support this app** is a design only. It doesn't take payments.
- It has only been used on one TV (Android 9).
- Check the Play Store's rules on accessibility access and debugging before a release.
