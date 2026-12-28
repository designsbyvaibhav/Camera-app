# Camera app

A Polaroid-style camera for the web. It opens on the live camera; one press takes the photo, and it
develops slowly in the gallery. Holding the shutter records a voice note with it. The design and rules are in [docs/plan.md](docs/plan.md), the approved
prototype in [docs/polaroid-softkeys.html](docs/polaroid-softkeys.html).

## The one rule that never changes

**No photo is ever deleted.** There is no delete button, gesture, menu or function, and `js/store.js`
can only add and read. Don't add one, and read the plan first if someone asks.

What the app can't prevent: photos live in the browser on that one device, so clearing the browser's
site data, or uninstalling the browser, removes them. The app asks the browser to protect them from
automatic clean-up. Installing it to the home screen makes that more likely to be granted, and on an
iPhone it matters most: Safari can clear sites that haven't been opened for a while.

## Run it

    npm start        # http://localhost:8080, no install needed
    npm test         # needs Playwright with Chromium

There is no build step: any static host can serve this folder. Phones only allow the camera on an
**https** address (localhost is the exception). Once it is open, use "Add to Home screen".

## Where things are

| File | What |
|---|---|
| `styles.css` | The look. Colours, sizes and transitions are in `:root` at the top |
| `js/settings.js` | Films, timings, zoom steps, tilts, photo size |
| `js/film.js` | Film looks, glow and grain, shared by the viewfinder and the saved photo |
| `js/warm.js` | The colours of Warm, the same table as in the Android app |
| `js/camera.js` | Starting and stopping the phone's camera |
| `js/app.js` | Viewfinder, swipe, zoom, shutter, recording |
| `js/voice.js` | The microphone, and how a voice is drawn |
| `js/hear.js` | Writing down what was said, on the device only |
| `js/pen.js` | Everything drawn with the blue pen, and handwriting |
| `js/gallery.js` | Timeline, Cards, developing |
| `js/keep.js` | Saving a copy of a Polaroid, or a poster, to the phone |
| `js/toast.js` | Short handwritten messages |
| `js/store.js` | Saving photos and voices (IndexedDB) |
| `sw.js` | Opens without internet |

## Android app

The `android` folder holds the native version (Kotlin, Compose, CameraX). It looks and works like the web
version, with full photos from the phone's camera and the film looks painted on the graphics chip. Its photos
are larger than the web version's (up to 2160 x 2160 instead of 1440 x 1440).

    cd android
    ./gradlew testDebugUnitTest    # rules, film looks and screens, no phone needed
    ./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk

**The signing key is not in this repository.** Put `polaroid.jks` and `keystore.properties` in `android/`
before building a release. An update only installs over the old app if it is signed with the same key, and
uninstalling removes the photos, so never lose it. For every update, raise `versionCode` and
`versionName` in `app/build.gradle.kts` and add an entry to [CHANGELOG.md](CHANGELOG.md).

Photos are files in the app's private storage, which gallery apps can't see. A photo only reaches the phone's
gallery (`Pictures/Polaroid`) when someone presses the save key on it (`Keep.kt`). Uninstalling the app removes
its photos; the saved copies stay. Voice notes work the same way (`Voice.kt`), but are never in the gallery. Colours, timings and films are in `Settings.kt`. The film look exists
twice and has to stay the same: `Develop.kt` for the photo and `Shaders.kt` for the viewfinder.

The web version is still called "Camera app".
