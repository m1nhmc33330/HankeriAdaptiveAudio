# Hankeri: Adaptive Audio (Android)

A starter Android Studio project for two synchronized local audio tracks with a smooth crossfade and optional volume-button combat toggle.

## Features
- Select two local audio files using Android's document picker (MP3 recommended).
- Starts both tracks together.
- Blue is audible in Calm mode; Red is audible in Combat mode.
- Either Volume Up or Volume Down toggles modes when the accessibility shortcut is enabled.
- Two-second smooth equal-power crossfade.
- Playback runs in a media-playback foreground service so it can continue with the screen off.

## Build
1. Install Android Studio (current stable) and Android SDK Platform 35.
2. Open this folder as a project.
3. Let Gradle sync and download dependencies.
4. Connect an Android phone, enable Developer options and USB debugging, then press Run.
5. Or choose **Build > Build APK(s)**. Android Studio writes the APK under `app/build/outputs/apk/debug/`.

## First use
1. Open Hankeri Adaptive Audio.
2. Choose the Blue MP3 and Red MP3.
3. Press **START BOTH TRACKS**.
4. To use hardware buttons, open Accessibility settings from the app and enable **Hankeri volume-key service**.
5. Press either volume button to crossfade between Calm and Combat.
6. Press **STOP PLAYBACK** in the app to stop both tracks.

## Important Android behavior
- The accessibility service is optional and must be explicitly enabled by the user. While enabled, it consumes both volume keys for switching; they won't adjust media volume.
- Some manufacturers restrict accessibility services or background services when the screen is off. Test on the target phone. Set the app's battery use to Unrestricted / Allow background activity if the device provides those options.
- Android may stop the service under memory pressure. This starter saves selected file permissions, but it does not yet restore playback automatically after a force-stop or reboot.
- This starter does not import Spotify offline downloads. Use actual local audio files that you own or are permitted to use.
- If another app takes audio focus, playback may be ducked or interrupted depending on device behavior. Do not use the app as a reason to operate a phone while cycling in traffic.

## Technical notes
- Kotlin, AndroidX Activity, AndroidX Media3 ExoPlayer.
- Two ExoPlayer instances are used to keep both timelines moving.
- Each player's volume is controlled independently.
- A smoothstep-eased equal-power crossfade is applied over 2 seconds.
- Hardware key interception uses an AccessibilityService with `canRequestFilterKeyEvents`.

## Known limitations of v1
- No in-app waveform or playback timeline UI.
- No automatic track alignment; both files start at 0:00. If their intros differ, edit/crop them beforehand or use aligned versions.
- The phone's accessibility service behavior with the screen off is manufacturer-dependent.
- The app currently uses a minimal persistent notification without media transport controls.

## Build the APK without installing Android Studio

This project includes a GitHub Actions workflow at `.github/workflows/build-apk.yml`.

1. Create a free GitHub account and a new empty repository.
2. Upload the contents of this project ZIP to the repository (extract the ZIP first; upload the files and folders inside it, including `.github`).
3. Open the repository's **Actions** tab and select **Build Android APK**.
4. Press **Run workflow** if it has not started automatically, then open the completed run.
5. Under **Artifacts**, download `HankeriAdaptiveAudio-debug-apk`. Extract that download to get `app-debug.apk`.
6. Transfer `app-debug.apk` to your Android phone and install it. Android may ask you to allow installation from that source.

This creates a debug APK. It is not a Play Store release, and the app still needs real-device testing, especially the volume-key accessibility shortcut and screen-off behavior.
