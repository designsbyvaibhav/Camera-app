# Changelog

Every version of the Android app, newest first. Add an entry with every new version.

To go back to an older version, build its commit with a higher `versionCode` and install it as an update.
Android doesn't install an older APK over a newer one, and uninstalling removes the photos in the app.

## Web version (28 Dec 2026)

The web version caught up with the Android app, 1.1 to 1.16:

- Two films, Mono and Warm. Photos already taken keep the look they were taken with.
- Voice notes of up to 20 seconds, with the red shutter, and the player on the Polaroid.
- The new Polaroids with handwriting, the timeline in rows of four, full-width Cards, the pen line while a photo
  develops (1.5 minutes), handwritten messages, and the save tab with almost straight corners.
- Sharper photos: up to 1440 x 1440 instead of 1080 x 1080.
- The A4 poster, but only in browsers that can write down speech on the device itself. Phones can't yet.

## 1.16 (28 Dec 2026)

- Voice notes can be 20 seconds long instead of 10. The phone also gets more time to write down what was said.
- The choice between Polaroid and A4 poster has almost straight corners, like the Polaroids.

Commit `c40a8ac`

## 1.15 (27 Dec 2026)

- A new film, Warm: lighter blue skies, golden yellows, rich reds and its own fine grain, measured from an edit by the owner.
- Only two films are left: Mono and Warm. Classic, Sunny and Cool are gone. Photos already taken keep their look.

Commit `83e7050`

## 1.14 (26 Dec 2026)

- While a photo develops, a blue pen draws a line around it. The circle and the time left are gone, and the date and time are there from the start.
- Photos develop in 1.5 minutes instead of 2.
- The month and dates in the gallery are smaller and in a new font, Instrument Sans. The weekday is gone and "Today" is no longer red.
- Handwritten messages are smaller.
- The small Polaroid in the save choice has no voice icon.

Commit `99435b1`

## 1.13 (26 Dec 2026)

- The A4 poster is only offered when the phone could write down what was said. Otherwise save saves the Polaroid.
- The phone writes down a voice note right after it is recorded, so the poster is ready when the photo is.

Commit `2cf5a2b`

## 1.12 (26 Dec 2026)

- The words on a poster are what was said, as the phone heard it. They can't be typed or changed.
- When the phone can't make out the words, the poster can be saved without them.

Commit `aa928fa`

## 1.11 (26 Dec 2026)

- A photo with a voice note can also be saved as an A4 poster to print, with what was said in handwriting.
- The phone writes down the words itself (English, Android 13 or newer). They can be corrected or typed before saving.
- Messages are short and handwritten at the top of the screen, stroke by stroke: red when something needs attention, blue for good news.

Commit `7633369`

## 1.10 (26 Dec 2026)

- Voice notes last up to 10 seconds. Longer ones recorded before stay as they are.
- The time in the red shutter counts down from 0:10.

Commit `b49e15a`

## 1.9 (26 Dec 2026)

- Cards shows full-width Polaroids, without the date panel beside them.
- Voice notes play right on the Polaroid in Cards. All of the white under the time plays and pauses.

Commit `45a82ad`

## 1.8 (26 Dec 2026)

- The round play button is back at the bottom. It and the player on the Polaroid work together.
- The timeline is a grid of four Polaroids per row, grouped by day.

Commit `1765d2d`

## 1.7 (26 Dec 2026)

- Voice notes play on the Polaroid itself, with a player drawn in the same blue pen as the date. The Polaroid grows a little longer for it.
- Playing can be paused and goes on from the same place.

Commit `6f21630`

## 1.6 (26 Dec 2026)

- Polaroids look like real ones: straight corners, an off-white card, a wider strip at the bottom.
- The date and time are handwritten in blue ink, on every Polaroid and on the copy saved to the phone.

Commit `fe42b6a`

## 1.5.1 (26 Dec 2026)

- The app asks for the camera and the microphone together when it first opens, so nothing interrupts the
  first voice note.

Commit `71de9ef`

## 1.5 (26 Dec 2026)

- The viewfinder stands still at the moment of the photo while a voice note is recorded.
- Zoom, gallery and changing film do nothing during a recording.
- The app opens in black and white (Mono), which has more contrast. Classic, Sunny and Cool follow.

Commit `e07af22`

## 1.4 (26 Dec 2026)

- The recording time is inside the red button, and the waves travel to the left.
- Slower, smoother animation: the shutter turns red, grows to both sides, then shows the waves and time.
- With a voice note, the blank Polaroid flies to the gallery key after the shutter is let go.

Commit `5e7006d`

## 1.3.1 (26 Dec 2026)

- Smaller text above the shutter.

Commit `6654a1c`

## 1.3 (26 Dec 2026)

- Voice notes: hold the shutter to take a photo and record up to 1 minute with it.
- A wave mark on Polaroids with a voice, and a play key up close.
- "Hold to record a voice note" above the shutter, which changes to "Recording".

Commit `21895c7`

## 1.2 (26 Dec 2026)

- Photos stay private in the app. Only the ones that are saved from the app reach the phone's gallery.
- Uninstalling the app removes its photos, without asking to keep them.

Commit `65c7af6`

## 1.1 (25 Dec 2026)

- Sharper photos, up to 2160 x 2160, with finer grain and a weaker glow.

Commit `4ec3286`

## 1.0 (25 Dec 2026)

- First Android app, with the design and films of the web version.

Commit `3cc1ef6`
