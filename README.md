# TV Remote

Use an Android phone as a pointer, D-pad, swipe and keyboard remote for an Android TV. It's being prepared for the Play Store.

A personal side project by Rishik Jha, designed and built with AI (Claude). The TV version of [PC Remote](https://github.com/RJCONTACT/pc-remote).

## Download

Latest version: **1.4.1** (early version)

- **Phone:** [TV-Remote-Phone.apk](https://github.com/RJCONTACT/tv-remote/releases/download/v1.4.1/TV-Remote-Phone.apk)
- **TV with Android 13 or newer:** [TV-Remote-TV-Android-13-or-newer.apk](https://github.com/RJCONTACT/tv-remote/releases/download/v1.4.1/TV-Remote-TV-Android-13-or-newer.apk)
- **TV with Android 12 or older:** [TV-Remote-TV-Android-12-or-older.apk](https://github.com/RJCONTACT/tv-remote/releases/download/v1.4.1/TV-Remote-TV-Android-12-or-older.apk)

You need the phone app and one TV app. [All versions and release notes](https://github.com/RJCONTACT/tv-remote/releases/)

## Set up

1. Install the phone app on an Android phone, and the TV app for your TV's Android version. The phone and TV must be on the same Wi-Fi.
2. Open TV Remote on the TV and choose **Turn on the remote**.
   - **Android 13 or newer:** turn on TV Remote in the TV's accessibility settings when they open.
   - **Android 12 or older:** first turn on USB or network debugging in the TV's developer options, then choose **Allow** when the TV asks.
3. Open TV Remote on the phone, choose the TV and type the code it shows.

## What it does

- **Point:** aim the phone at the TV and a pointer follows
- **D-pad and Swipe:** move around, tap for OK, hold for more options
- **Keyboard:** type on the phone, and the text appears on the TV
- **Apps:** a drawer with the apps on your TV, entertainment first. Tap one to open it on the TV
- **Your layout:** in **Settings → Main controls**, choose **Bottom** to move the round control within thumb reach, or keep it at the **Top**
- **Media and power:** play, volume, input, home, sleep

## What's here

- `phone/`: the phone app (Android 8 or later). The screen is one HTML file, `phone/assets/remote.html`.
- `tv/`: the TV app. It receives messages from the paired phone and presses the TV's buttons. `tv/src` is shared, `tv/full` adds full control, and `tv/play` is the Google Play version without it.
- `test/`: checks for the connection, pointer, scrolling and phone screens.
- `release/`: a guide and packing script for testers, and a draft privacy policy.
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
- The full version, including the app drawer, has only been used on one TV (Android 9). The Play version hasn't controlled a TV yet.
- Some TVs turn off their Wi-Fi when asleep, so Wake may not work.
