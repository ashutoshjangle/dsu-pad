<p align="center"><img src="docs/logo.svg" width="128" alt=""></p>
<h1 align="center">DSU Pad</h1>
<p align="center">Turns an Android phone into a wireless motion gamepad for programs that take DSU controllers.</p>

![The gamepad](docs/screenshot-pad.png)

- Two sticks, a D-pad and all buttons, with several fingers at once
- The phone's gyroscope and accelerometer, at up to 200 readings a second
- **Reset gyro**: hold the phone however you like and make that the centre
- Haptic feedback, in three strengths
- No ads, accounts or tracking. It talks only to the programs that connect to it

## Install

Download the APK from the [latest release](../../releases/latest) and open it on the phone (Android 8.0 or later).
Android asks you to allow installs from the app you open it with.

## Connect

1. Put the phone and the computer on the same network and open DSU Pad. It shows an address such as `192.168.1.20:26760`.
2. Enter that address in the DSU settings of the game or emulator, and choose the same slot there and in the app's
   Settings. Slots are numbered 0 to 3, and the app starts on slot 0.
3. In Settings, set **Playing on** to what you use. The two kinds expect the face buttons in a different order and
   different motion axes. If A and B are swapped, or motion turns the wrong way, try the other one.

The app sends only while it is on screen. DSU has no password, so use it on a network you trust.
The phone's address can change when it rejoins the network. If the game stops seeing it, compare the two addresses.

![Settings](docs/screenshot-settings.png)

## Gyro

Hold the phone the way you play and tap **Reset gyro**. That position becomes the neutral one, like a controller held
flat, and the game starts motion over. The first button you press after opening the app does the same.

If nothing moves, check that motion controls are on in the game, and that a mouse mode is not using motion instead.

If the aim jumps, look at the Wi-Fi first: a game cannot turn smoothly while packets pause. A strong 5 GHz signal helps,
and so can connecting the computer to the phone's hotspot.

## Haptic feedback

The phone vibrates when you press a button, and lightly when a stick reaches its edge. This is the app's own feedback.
A game's rumble does not reach the phone.

## Check it without a game

    python3 tools/dsu_client.py <phone IP, without the port>

This prints the buttons, sticks and motion the phone sends. With "Native game ports", A and B, and X and Y, show swapped
here. Held still, just after Reset gyro, acceleration reads about `0 0 -1` with "Native game ports" and `0 -1 0` with
"Emulators".

## Build

Needs JDK 17 and the Android SDK (platform 36).

    ./gradlew testDebugUnitTest assembleRelease

The APK is `app/build/outputs/apk/release/app-release.apk`. It is signed with your computer's own debug key.

## Note

This is an independent project. It is not affiliated with or endorsed by any console, game or emulator maker, and it
contains no games or game files.
