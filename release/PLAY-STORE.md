# Getting TV Remote onto the Play Store

Rules read from Google's own help pages on 26 December 2026.

## Only Rishik can do these

1. Open a Play Console developer account (one-time fee) and pass Google's identity check.
2. Accept Google's developer terms.
3. Find at least 12 people for a closed test. New personal accounts must keep 12 testers for 14 days in a row before release.
4. Add the UPI ID and name in `phone/assets/remote.html`, under **Support**. Check it by sending ₹1 from someone else's phone.
5. Publish the privacy policy at a public link, with a contact email in it.

No Google payments profile, bank details or tax details are needed for UPI donations. They would be if donations moved to Google Play's billing.

## Files to upload

- Phone app: `dist/TV-Remote-Phone.aab` (version 1.2, targets Android 16)
- TV app: `dist/TV-Remote-TV-Play.aab` (version 1.0, targets Android 14)

They are separate apps in Play Console. `build.sh` makes both, and `test/packages.sh` checks them.

## Still to do

- Try the phone app on a phone with Android 15 or 16. It now has to leave room for the status bar and keyboard itself.
- Try the Play TV app on a TV with Android 13 or later.
- Store page for each app: description, 512 px icon, feature graphic and screenshots, plus a TV banner for the TV app.
- A short video of the TV app's consent screen, for Google's accessibility form.
- Google's forms: data safety, content rating and target audience.

## The TV app has two versions

- `TV-Remote-TV.apk`: full control through the TV's debugging port. Install it directly; don't submit it. Google bans apps that change settings without permission or get around security protections.
- `TV-Remote-TV-Play.apk`: for Google Play. No debugging code. `test/play.sh` checks that. It has its own package name, so the two never replace each other.

What the Play version can do:

- **Android 13 or later:** arrow keys, OK and scrolling use Android's own actions for this. Not tried on a real TV yet.
- **Android 12 or earlier:** the pointer, back, home, volume and typing work through accessibility access, but some apps won't respond to the arrow keys. Sleep, wake, input and menu may not work.
- **TVs with no accessibility page:** it can't be turned on. Rishik's TV (Android 9) appears to be one: the usual shortcut leads nowhere.

It needs trying on a TV with Android 13 or later before it's submitted.

## Donations

Google says a tip is a peer-to-peer payment, and doesn't need its billing, when all of it goes to the creator and it unlocks nothing. This app fits that wording, but the reviewer decides. If they object, switch to Google Play's billing or remove the button.
