# neon Clock for Android (version 1.2.0)

Private app, id `app.neon.clock`. Not for the Play Store.

**Status: not yet compiled.** The Android code was written without an Android SDK. Treat the first build as the first test.

`android/` is not in this folder yet. `npm run setup` generates it with Capacitor and adds the neon native code.

## Get APKs without installing anything (GitHub)
1. Create a **private** GitHub repository and upload the contents of this folder, including `.github`.
2. Open Actions > Build APKs > Run workflow.
3. Download `neon-clock-debug` from the finished run, unzip it and open the APK on your phone. Allow "Install unknown apps" when asked.

For the release APK, make a signing key once (needs a JDK):

    keytool -genkeypair -v -keystore neon.jks -alias neon -keyalg RSA -keysize 4096 -validity 10000
    base64 -w0 neon.jks > neon.b64        # macOS: base64 -i neon.jks -o neon.b64

Use one password for both prompts. Add repository secrets `NEON_KEYSTORE_B64` (contents of neon.b64) and `NEON_KEYSTORE_PASSWORD`, then run the workflow again.

**Back up neon.jks and its password.** Without them you cannot install an update over the release app.

## Build on your computer
Needs Node 22, JDK 21 and a current Android Studio with SDK 35.

    npm install
    npm run setup            # creates the Android Studio project in ./android
    npx cap open android     # or:
    npm run apk:debug

Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`

Release (macOS or Linux):

    NEON_KEYSTORE=/full/path/neon.jks NEON_KEYSTORE_PASSWORD='…' npm run apk:release

Release APK: `android/app/build/outputs/apk/release/app-release.apk`. Without the two variables it is unsigned and will not install.
On Windows, set the variables, run `npm run setup`, then `gradlew.bat assembleRelease` inside `android`.

## First launch
Open menu > Clock settings > Android permissions and allow all four. "Unrestricted battery" opens the system list; find neon Clock there. Some phone makers also need auto-start enabled.

## Test before relying on it
Keep a second alarm until these pass:
- Alarm one or two minutes ahead with the screen locked
- The same after swiping the app away
- The same after restarting the phone and unlocking it
- Snooze, then open the app: it shows as snoozed
- A repeating alarm shows its next day after ringing
- A one-minute timer with the app in the background
- Stopwatch left running, app closed and reopened
- Change time zone, check alarm and World Clock times
- Light and dark mode, large font size, back button

## App icon
- One adaptive icon (blue tile, silver clock) in light and dark mode.
- With themed icons / colour palette on, the phone tints the one-colour layer, light or dark to match the system.

## Colours
Clock settings > Theme colour: System palette (Android 12+) or neon Teal and the other fixed colours. The native ringing screen stays teal.

## Ask iris
Simple commands (alarms, timers, city times) work offline. Open questions need your own server, because an API key must not be inside an APK. API use is billed to your Anthropic account.

    cd server
    npx wrangler deploy iris-worker.js --name neon-iris --compatibility-date 2026-01-01
    npx wrangler secret put ANTHROPIC_API_KEY --name neon-iris
    npx wrangler secret put IRIS_TOKEN --name neon-iris     # a long random string you choose

In the app, Clock settings > Ask iris: enter the Worker address and the same token. Open questions send your alarm times and labels and saved cities to that server and to Anthropic.

## Updating
1. Edit `www/index.html` (the app) or `native/` (Android code). Do not edit copies inside `android/`; setup overwrites them.
2. In `package.json`, raise `versionCode` by 1 and change `version`. Also update the version text in the About panel.
3. Build again and install over the old app. Data is kept when the signing key matches.

Debug builds install beside the release app. Each GitHub run signs debug builds with a new key, so uninstall the old debug app first. Do not keep alarms on in both apps.

## Limits
- Needs Android 8.0 or newer.
- After a restart, alarms are restored only once the phone has been unlocked.
- Force-stopping the app in system settings cancels its alarms until you open it again.
- A ringing alarm silences itself after 10 minutes and leaves a "Missed" notification.
- Phones stay upright. Tablets rotate and use a side rail and two-pane layouts.
- The ringing screen is a native dark teal screen. It does not follow the light theme or accent colour.
- Volume is also limited by the phone's alarm volume.
