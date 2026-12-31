# Focus Lock

Keeps only the apps you choose on an Android phone (Android 10 or newer) and hides the rest.
The phone's owner must be an adult who has agreed to it. The app has no internet permission and
does not read messages, track location or report to anyone.

## Before you start

- Back up photos, contacts and **Zalo messages**. The setup erases the phone.
- Make sure he can sign in to Zalo, the bank and Google again (passwords, SIM card for codes).
- On a computer, install Google's "SDK Platform-Tools" (this gives you `adb`) and have a USB data cable.

## Set up

1. Factory reset the phone. During setup, **skip signing in to Google** and any phone-maker account.
   Android refuses step 4 if an account already exists.
2. In Settings > About phone, tap **Build number** 7 times. In Developer options, turn on **USB debugging**.
   On Xiaomi phones, also turn on **USB debugging (Security settings)** and **Install via USB** if shown.
3. Connect the cable, accept the prompt on the phone, then run:
   `adb install app-debug.apk`
4. Then run:
   `adb shell dpm set-device-owner org.family.focuslock/.AdminReceiver`
   It should say `Success`.
5. Now sign in to Google and install Zalo and the bank app from the Play Store. Sign in to both.
6. Turn off Developer options, then **open the bank app and check that it works**.

## Test run (15 minutes)

1. Open Focus Lock together. He reads the agreement, ticks the apps to keep (including the bank app)
   and ticks the consent box.
2. Tap **Try it for 15 minutes**. The trial needs no PIN and ends by itself.
3. Check: a phone call in and out, an SMS, a Zalo message and call, sending a photo in Zalo,
   and a bank login. Check that the Play Store, browser and games are gone.
4. Tap **Stop the trial**. Check that the hidden apps come back.

## Full lock

The person he trusts enters a 6 to 12 digit PIN, then he taps **Turn on the lock**.

- **Open for updates** (PIN): brings back every app, including the Play Store, for 30 minutes.
  Do this about every two weeks, because Zalo and bank apps stop working when they are too old.
- **Unlock or change apps** (PIN): goes back to the setup page.
- **End the agreement** (no PIN): he can always do this. Everything unlocks after 24 hours,
  and the app gives up its control and can be uninstalled. This also helps if the PIN is forgotten.

## Limits

- Wiping the phone from recovery mode (the button combination at startup) removes the lock.
- It can't block mini-games inside Zalo or the bank app, or other devices.
- Settings stays open, for Wi-Fi and emergencies.

## Build it yourself

`gradle testDebugUnitTest assembleDebug` with the Android SDK installed.
The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
