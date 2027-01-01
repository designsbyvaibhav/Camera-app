# Polaroid memory app: plan

Last updated: 25 Dec 2026

## Start here (for Claude Code)

Build this as a real Android app that runs on a phone.

- **Design source:** `polaroid-softkeys.html`, sent together with this file. Where this plan and the prototype disagree, follow the section "Polaroid app soft keys" below, then the prototype. It is a working web prototype of the approved flow and the current look. Open it in a browser and match it. The file is large because the sample photos are embedded as base64 on two long lines (`const S=` and `const VIEWS=`), so search it instead of reading it whole.
- **The user flow is fixed.** Don't add screens, buttons, onboarding or settings.
- **No photo is ever deleted.** See "The one rule that never changes" below.
- **The look is still being refined,** so keep colours, sizes and timings in one place where they are easy to change.
- **First goal:** the app installed on a real phone, with the live camera, the four films, one-press saving, and photos that are still there after a restart.

### Suggested tech (not decided)

- Kotlin with Jetpack Compose, and CameraX for the camera.
- Photos saved as files in the app's private storage, with a small Room database for the date, time and film.
- No account, no internet and no backend in the first version. Camera is the only permission, plus the microphone for voice notes, asked together when the app first opens.

### Build order

1. Project that installs and opens on the phone, straight into the live camera.
2. Camera screen: white body, black glass, then gallery key, shutter and zoom switch in one row.
3. Live film looks in the viewfinder, with the swipe between them.
4. Shutter: click, blink, save, and a blank Polaroid shrinks into the gallery key.
5. Saving, then the gallery with Timeline and Cards, and photos developing there.
6. Test on the phone: smooth viewfinder, correct photo rotation, camera permission refused, app closed or phone locked straight after pressing the shutter (the photo must still be saved), several quick shots in a row.

### Exact behaviour

- **Square photos, 1:1, on every phone.** The photo is never taken from the shape of the screen. Save every photo at one fixed size, 1080 x 1080 pixels, after rotating it upright. The square is as wide as the camera picture, placed 42% of the way down the leftover height. If the camera picture is ever wider than it is tall, the square uses its full height instead.
- **Viewfinder on different screens:** the camera picture fills whatever space the phone gives it. The square stays bright and everything outside it is dimmed (black at about 64%). What is bright is exactly what is saved. Test on a tall phone, a short phone and a tablet.
- **Zoom:** steps of 1, 1.25, 1.5, 2, 2.5 and 3 times. Holding a key keeps going. The level shows on the glass for about a second.
- **Shutter:** one press and you're done. The viewfinder blinks black for about a quarter of a second, with a short click sound and a light vibration. A blank, undeveloped Polaroid appears and shrinks into the gallery key in about half a second, and the key gives a small nudge. The picture itself is not shown and nothing needs tapping. The camera is ready for the next shot while this plays.
- **Developing happens in the gallery:** 1.5 minutes on Android (2 minutes until version 1.14, and still on the web), counted from the moment the photo was taken, not from when the gallery is opened. It carries on while the app is closed, so someone who looks an hour later sees finished photos. The picture starts as dark grey-blue (#3D4247) and stays dark for about the first 12%. It then comes up slowly, reaching about 22% at 45% of the time and 60% at 75%, under a milky grey-green wash (#8B8A76) that fades away at the end.
- **Progress:** while a photo develops, a small ring fills up in the white strip under the picture, next to the time left ("2 min left", "50 sec left", "Almost there"). When it finishes, both are replaced by the time the photo was taken. It works the same in Timeline and Cards. This is the web version; Android has the pen line below.
- **Progress on Android (changed 26 Dec 2026):** no ring and no time left. The Polaroid looks finished, with its date and time, and a blue pen slowly draws a line around the photo, starting at the top left. When the line is closed, the photo is ready and the line fades. The same in the timeline, in Cards and up close.
- **Voice note (Android, added 26 Dec 2026):** holding the shutter for about a third of a second takes the photo and records a voice with it until it is let go, for up to 20 seconds (it was 1 minute until version 1.10, then 10 seconds until 1.16; longer ones recorded before still play in full). The shutter stretches to the full width and turns red, with the seconds left on the right, counting down from 0:20, and white wave lines that follow the voice and travel to the left; gallery and zoom fade away meanwhile. The words "Hold to record a voice note" stand above the shutter and roll over to "Recording". The viewfinder stands still at the moment of the photo until the voice is finished. The blank Polaroid flies into the gallery key when the voice is finished. A Polaroid with a voice has a small wave mark in its white strip. Up close, a play key at the bottom left plays it, with a ring for how far it is; tapping again pauses it. Voices stay inside the app, and like photos they are never deleted.
- **Changing film:** swipe left for the next film, right for the previous one. The new look wipes in under the finger, and letting go after about 44 px confirms it. The film's name shows near the bottom of the viewfinder during the swipe, then fades about a second after. It also shows once when the camera opens. It stops at the first and last film. Offer the same change through the phone's screen reader.
- **Cards on Android (changed 26 Dec 2026):** one straight Polaroid per row, almost as wide as the screen, with nothing around it: the date is already written on the Polaroid. One with a voice note has its player right there, so it can be heard while scrolling. All of the white under the time plays and pauses, from edge to edge, so it is hard to miss. Only one voice plays at a time; it pauses when its Polaroid scrolls out of sight or the camera opens. The web version keeps its cards.
- **Timeline on Android (changed 26 Dec 2026):** a grid of four Polaroids per row, grouped by day, newest first. Each day has a small grey heading ("Today" or "25 December", no weekday), so the Polaroids get the attention. Polaroids tilt a little and grow slightly as they scroll up from the bottom. They are too small to write on, so they only show a voice mark and the developing line; the date and time appear when one is opened. The web version keeps the timeline below.
- **Timeline (web):** newest first. The day number shows once per day. Photos start at 60% size with extra tilt at the bottom of the screen, then grow and settle as they scroll up. Resting tilts are between -4 and 3.5 degrees.
- **Cards:** newest first, one card per photo, no tilt.
- **Up close (added after trying it on a phone):** tapping a Polaroid in Timeline or Cards lifts that same Polaroid out of its place; it straightens and grows until it fills the screen, still developing if it was. Up close the white strip shows the date, with the time smaller below it. A round soft key with a cross at the bottom puts it back where it lay; so does tapping anywhere or the phone's back button. At the bottom right, a matching key saves a copy of the finished Polaroid, frame, date and time included, to the phone; it is dimmed until the photo has developed. Nothing else is on this view, and there is no delete.
- **Reduced motion:** respect the phone's setting and skip these animations.

### Film settings

First soften the picture slightly and let bright areas glow a little, like a real Polaroid lens (`LENS` in `js/settings.js`). Then, for each pixel: reduce saturation, darken towards the edges, apply a gentle S-curve (45% strength), then map black and white to the two tints. Add light film grain to the saved photo and the viewfinder (decided after trying it on a phone; strength is `GRAIN` in `js/settings.js`), and a faint warm glow in the top-left corner (white for Mono, pale blue for Cool). The exact code is the `paint` function in the prototype.

| Film | Saturation | Black becomes (RGB) | White becomes (RGB) | Edge darkening |
|---|---|---|---|---|
| Classic | 0.86 | 34, 32, 40 | 252, 246, 228 | 0.16 |
| Sunny | 1.02 | 48, 28, 24 | 255, 240, 200 | 0.12 |
| Cool | 0.74 | 26, 38, 54 | 236, 246, 244 | 0.16 |
| Mono | 0 | 32, 31, 33 | 246, 245, 242 | 0.20 |

**Android (26 Dec 2026):** the app opens with Mono, which is now the first film, then Classic, Sunny and Cool. Its Mono has more contrast: black 14, 14, 15, white 252, 251, 249, a stronger S-curve (85%) and a weaker corner glow. The web version keeps the table above.

**Android (27 Dec 2026):** only two films, Mono and Warm, in that order (decided 27 Dec 2026). Classic, Sunny and Cool are gone; photos already taken keep the look they were taken with. The web version still has four.

- **Warm** copies the owner's own edit of a temple photo at full strength (Snapseed: brightness +21, contrast +10, saturation +31, ambiance +20, shadows +35, warmth +18, then film KG1 200 with grain +25).
  - **Colours:** the table in `warm.cube` (13 x 13 x 13), measured by comparing the original with the edit. It holds both Snapseed steps. Blend between its points, in the viewfinder and in the saved photo.
  - **Nothing else from the other films:** no glow, no darker edges, no corner light, no S-curve.
  - **Grain:** its own, stronger in bright areas. Its spread (standard deviation) is about 4 out of 255 times the brightness (0 to 1), at 1220 pixels across.
  - **Still a guess:** greens, as there were hardly any in that photo. Check leaves, grass and faces on a phone.

### Not in the real app

- Tapping the picture to switch between sample photos and the real camera, and the message about it. That is only for the prototype.
- The sample photos and the "Clear them and start empty" link. A new user sees one empty Polaroid in the gallery.

### Earlier prototypes, for comparison

| Prototype | What it is | Link |
|---|---|---|
| 1. Polaroid app prototype | Yellow toy camera. The user flow comes from here. | https://claude.ai/artifact/UymT7pSUdHxA7V12Qxrvz6 |
| 2. Polaroid app minimal | Clean white style with a full-bleed camera. | https://claude.ai/artifact/9x7pMDZrVgsyBXcApjBoUM |
| 3. Polaroid app tactile | The phone looks like a real white camera. | https://claude.ai/artifact/Wnap29vVUgAbnjdcyjaqWt |
| 4. Polaroid app keys | New direction, being explored. | https://claude.ai/artifact/FnaRPmg4E7g28pDjurYVmT |
| 5. Polaroid app soft keys | Layout of 4 with the look of 3. | https://claude.ai/artifact/J7eowkHpCsjZYQsKFCk4i9 |

These links may open only for the owner. The prototypes don't save photos, and the live camera in them has not been tested on a device.

## Explored direction: "Polaroid app keys"

**Not chosen, kept for reference.** Don't build this one. The chosen design is "Polaroid app soft keys", in the next section, which took only the key placement and zoom from here. This direction shares the idea and the photo behaviour, but none of the earlier design language.

- **Reference (REF-007):** a small white handheld recorder with a black screen and a row of keys (Pinterest screenshot, 25 Dec 2026. Link: to add). Only the body and the keys are used, nothing from its screen.
- **Screen:** the camera fills the whole top part, with nothing on top of it. The photo is the full-width square from the middle.
- **Keys, left to right:** gallery (with an icon), a red shutter in the centre, and zoom in above zoom out. Light grey keys with dark lines between them and round dished centres.
- **Zoom:** 1, 1.25, 1.5, 2, 2.5 and 3 times. Holding a key keeps going.
- **Films:** swipe on the camera, as before. The name shows for a moment, then fades.
- **Gallery (suggested):** opens on the same black screen instead of a separate page. Zoom in shows the timeline, zoom out shows the cards. The gallery key or the shutter goes back to the camera.
- **Type:** Inter only, light weight for large numbers.
- **Colour:** white and light grey body, black screen, red only on the shutter.
- **Prototype file:** `polaroid-keys.html`

## Combination: "Polaroid app soft keys"

**Chosen design.** The key placement from "Polaroid app keys", which we like, with the soft white look of prototype 3.

- **Screen:** the camera fills the top inside a thin black border, with no buttons or marks on it. The square that becomes the photo is bright, and the picture above and below it is dimmed.
- **Buttons in one row, all the same height:** square gallery key on the left, round shutter in the centre, square zoom switch on the right (in above out). The two squares share a small corner radius, about a fifth of their height.
- **Layout is final.** Only the look of the keys is still being refined.
- **The shutter is the main action.** It is a soft dip with no outline: the body swells up gently around it, then sinks in like a thumbprint in clay. Light comes from the top left, so the upper left of the dip is in shade and the lower right is bright. Pressing it makes the dip darker and deeper, and it eases back when released. (REF-008, to review)
- **Gallery and zoom** use the same soft material with a much shallower dip, no outline and grey icons, so they stay quieter than the shutter. A soft groove separates zoom in from zoom out. Pressing deepens the dip slightly. No photos or black background on the gallery key.
- **Shutter colour:** white (decided).
- **Zoom:** 1 to 3 times, same steps as "Polaroid app keys".
- **Gallery:** Timeline and Cards, as in prototype 3. No navigation bar: photos fill the whole screen. Two shallow soft keys float in the bottom corners with a plain drop shadow: back to camera on the left, and a two-part view switch on the right. The chosen view stays pressed in, with a darker icon.
- **Films, type and colours:** as in prototype 3.
- **Prototype file:** `polaroid-softkeys.html`

## The idea

An Android app for taking Polaroid-style photos directly in the app. The Polaroids build up into a collection of memories: places you went, or a daily moment you want to remember.

## The one rule that never changes

**No photo is ever deleted.** That is the whole point of a Polaroid. Don't build a delete button, gesture or menu, and don't clear photos to save space. If anyone asks for a delete feature later, including the owner of this project, remind them of this rule before doing anything.

## Decided

- **Behaves like a real Polaroid camera.** One shot, no retakes, no edits.
- **Photos are always square (1:1)**, the same on every phone, like real Polaroid film.
- **No folders.** A real Polaroid camera doesn't have them. Photos are one continuous series.
- **Every shot saves automatically** with the date and time it was taken.
- **The gallery has two views:** the scrolling timeline, and a card view for simply scrolling through every photo.
- **The timeline looks casual.** Photos seem to be just lying there, not arranged too seriously.
- **Opens straight to the camera.** No splash screen, no intro, no onboarding.
- **Only two places: the camera and the gallery.** Nothing else to it.
- **Fast, no thinking.** Open the camera, take the photo, put your phone away.
- **The phone looks and feels like a real camera** (skeuomorphic, but modern). Only three controls on it: gallery, shutter and zoom. No flash. The only text on the body is the line above the shutter that explains voice notes.
- **A few film filters, changed only by swiping the viewfinder.** No filter buttons or list. You see the look live, before you shoot.
- **Nothing looks like a plain camera photo.** The viewfinder and every photo always have a Polaroid feel.
- **No preview after the shot.** You press the shutter and put your phone away.
- **Photos develop in the gallery, slowly, and show how far they are.** This keeps the anticipation.
- **User flow is fixed:** open to the camera, press the shutter, done. Open the gallery when you want to look back.
- **Cards show the whole photo inside a small white Polaroid frame**, not cropped.
- **Visual style: modern and minimal**, based on REF-001 and REF-002. Not the toy-camera look of the first prototype. The camera screen adds realistic materials, based on REF-005, REF-006 and REF-008.
- **Mobile app, Android.** Kotlin, in the `android` folder (chosen 25 Dec 2026 for the best camera and performance).
- **Name: Polaroid.** It is a registered brand, so a public release would need another name.
- **Android photos: as sharp as the camera allows, with a little fine grain.** Up to 2160 x 2160, no softening, a weaker glow (after trying it on a phone). The web version keeps its softer look.
- **The save tab on Android (Polaroid or A4 poster) has almost straight corners (27 Dec 2026):** a radius of 4. Polaroids are cut straight, so a very round tab around them looked wrong. The round keys below it stay round.
- **Android Polaroids look like REF-009 (26 Dec 2026):** straight corners, warm off-white card, a wide strip at the bottom and a shadow that stays close. The date is handwritten in blue ink with the time smaller below it, on every Polaroid and also on the saved copy. The font is Nothing You Could Do (free, SIL Open Font License). Proportions are in `Settings.kt`.
- **Player on the Polaroid (Android, 26 Dec 2026):** up close, a Polaroid with a voice note grows a little longer at the bottom and shows a player drawn with the same blue pen as the date: ">" to play, two strokes to pause, one gentle wave that follows how loud the voice is, and the time. The part already played is dark, the rest is light. The round play key at the bottom left stays, because it is easier to find and to hit; both work the same voice. Pausing keeps the place. The saved copy has no player.
- **A4 poster (Android, 26 Dec 2026):** saving a Polaroid with a voice note offers two things: the Polaroid, or an A4 poster to print (2480 x 3508, 300 dots per inch). The poster has the date and time centred at the top, exactly as on the Polaroid, then the photo and what was said, all in the same blue handwriting, with a line that loops from the words to the photo. The phone writes down the words itself, in English only for now, so a recording never leaves the phone. They go on the poster as the phone heard them; nobody can type or correct them. **What was said stays as it was said:** a voice note holds what was in your mind at that moment, and being able to change it would take away its essence (decided 26 Dec 2026). When the phone can't make out any words (or is older than Android 13), the poster isn't offered at all, so nobody gets their hopes up; save then saves the Polaroid. The phone listens right after the recording, while the photo develops. A photo without a voice note can only be saved as a Polaroid. See REF-010.
- **Messages (Android, 26 Dec 2026):** short, handwritten at the top of the screen, and written out stroke by stroke as if someone writes them there. Red ink when something needs attention, blue for good news. Two lines at most. When the phone is set to skip animations they appear at once.
- **App icon:** a plain white Polaroid frame on red. It stays the same; Android can't show progress on it.

## Web version (28 Dec 2026)

**The web version now looks and works like the Android app (decided 28 Dec 2026).** Where the text above says that something is only on Android, or that the web version keeps its own, that is history: the films, voice notes, Polaroids, timeline, Cards, developing line, messages, save tab and poster are the same in both. What still differs:

- Photos are up to 1440 x 1440, from the browser's camera picture (Android: 2160).
- Saved copies go to the phone's downloads, or through the share sheet on an iPhone.
- The poster is only offered where the browser writes down speech on the device itself (Chrome on a computer). Sound is never sent to a server for it. Phones are not asked, because asking a browser without it can crash the page.
- Voices and their words have their own databases in the browser, so the one with the photos never had to change.

## Waiting for the next version

The owner decides when these are built. Until they ask for it, show images only: don't change the app and don't make an APK (decided 26 Dec 2026).

Nothing yet. The last list went into 1.16.

## Leaning towards

- Timeline on the left instead of in the centre.

## Suggested, not decided yet

- **Messages that can't be missed (1 Jan 2027).** The owner often misses them, because nothing announces them. The writing stays as it is; what changes is how a red message arrives. Shown as a page to try, not built yet.
  - Two short vibrations (35 ms, 105 ms apart) with two soft knocks, clearly different from the single click and buzz of the shutter.
  - At the same two moments a red light swells at the top: inside the glass of the viewfinder, or from the top edge in the gallery. It fades in about 1.5 seconds.
  - The writing starts 0.3 seconds later, so there is time to look up.
  - Good news gets one light vibration (12 ms), without sound or light.
  - To settle when building: no knocks or vibration while a voice is being recorded, because they would end up in the recording. iPhones can't vibrate from a web page; there it is sound and light.
- Only the time on the white strip, in small print. The date already sits on the timeline.
- Polaroids sit to the right of the timeline: larger, slightly offset, overlapping a little.
- An empty Polaroid in the gallery when there are no photos yet. Tapping it goes back to the camera.
- Four films to start: Classic, Sunny, Cool and Mono. The film is picked before the shot and can't be changed after.
- Later: tapping a Polaroid opens it pinned up, with short notes underneath.

## Screens

1. **Camera:** the app opens here. Press the shutter and the photo is saved.
2. **Gallery:** switch between Timeline and Cards.

## Visual style (chosen design)

- **Background:** white fading to a very light grey. The photos bring the colour.
- **Text and buttons:** near-black #2A2A2F, grey #6F6F78.
- **One accent:** red #D5342A, only for today's date.
- **Type:** Barlow Condensed for dates and times, Inter for everything else. On Android the gallery's month and day headings are in Instrument Sans (free, SIL Open Font License; width 86): the month 14.5 semi-bold in `#45454D`, the days 12 in `#5E5E67`. Handwritten messages are size 16.
- **Shape:** soft wide shadows, slightly rounded corners, small tilts on the timeline and none on the cards.
- **Camera body:** clean, cool white with soft light and shadow. No grain, no beige or green tint.
- **Viewfinder:** black glass with a thin border, filling everything above the button row. No buttons on it. The photo square is bright and the rest is dimmed.
- **Buttons:** see "Polaroid app soft keys" above.
- **Films:** nothing on the body. The name appears on the glass for a moment while swiping.
- **After the shot:** a blink, a soft click, and a blank Polaroid shrinking into the gallery key. The picture is not shown.

## References

### REF-001: Photo timeline onboarding screens

- **Source:** Pinterest, posted by "woinles" (screen recording, 25 Dec 2026). Link: to add.
- **What we like:** the casual placement, and how the timeline feels to scroll.
- **What it does:**
  - Small dates run down the centre, with photos on alternating sides.
  - Each photo has a slightly different tilt and a soft shadow.
  - Photos appear small, then grow and settle as the timeline moves.
  - It ends on blank placeholder cards.
  - Another screen shows a photo held by a red pin, with a caption and short notes below.
- **What we'd change:** dates move to the left, and photos get a white Polaroid frame (the ones in that timeline have none).

### REF-002: Photo diary app screens

- **Source:** Pinterest, posted by "Yinan Jia" (screenshot, 25 Dec 2026). Link: to add.
- **What we like:** the right-hand screen, a card view of all the photos.
- **What it does:** one card per entry, with a large day number and weekday on the left and a wide photo on the right. A month heading sits on top.
- **What we'd change:** no weather, notes or edit buttons. Each photo sits in a small Polaroid frame with the time in small print, and keeps its film look.

### REF-003: Camera screen

- **Source:** Pinterest, found on Cosmos (screenshot, 25 Dec 2026). Link: to add.
- **What we like:** the full-bleed camera with a single shutter button at the bottom.
- **What it does:** the image has rounded lower corners on a black base. A white shutter in a translucent ring overlaps the edge, with small dark round buttons either side and a glass label above.
- **What we'd change:** gallery instead of flash, no zoom, film names instead of the label.

### REF-004: Polaroid app concept

- **Source:** Pinterest, posted by "sauvegarde" (screenshot, 25 Dec 2026). Link: to add.
- **What it does:** a retro camera body with a slot the photo comes out of, and filters, shutter and photo pocket along the bottom.
- **What we took:** nothing in the end. We tried the slot and dropped it.

### REF-005: Phone as a white camera

- **Source:** Pinterest, posted by Alexandre Lecointe, credited to Haolun Yang on X (screenshot, 25 Dec 2026). Link: to add.
- **What we like:** it is only a phone screen, but it feels like holding a real camera.
- **What we'd change:** none of its buttons are used, only the feel.

### REF-006: Camera controls

- **Source:** Pinterest, from Dribbble, by "yuhang" (screenshot, 25 Dec 2026). Link: to add.
- **What we like:** the bottom half, where the buttons are. Plain white shutter and photos in a dark window.
- **What we'd change:** only our own controls. We tried film names printed around the shutter and dropped them.

### REF-008: Soft dip button

- **Source:** Pinterest, a soft blue-grey button with a fingerprint (screenshot, 25 Dec 2026). Link: to add.
- **What we like:** it looks real, soft, natural and ready to be touched.
- **What we'd change:** no fingerprint and no small light. Our body colour instead of blue.

### REF-009: Polaroid with handwriting

- **Source:** Pinterest, posted by Oksana Rublenko, "Minimal Travel Branding" (screenshot, 26 Dec 2026). Link: to add.
- **What we like:** the whole Polaroid: its proportions, off-white card, straight corners, and two small lines of blue handwriting.
- **What we took:** all of it. The place name becomes the date, and the year becomes the time.

### REF-010: Poster with a handwritten quote

- **Source:** "Rehanas Boghjørne" poster (image, 26 Dec 2026). Link: to add.
- **What we like:** the calm grey page, one photo, and a handwritten quote with a looping arrow to the photo.
- **What we'd change:** no paragraph. The heading becomes the date, the number becomes the time, and the quote is what was said in the voice note.

## Open questions

- Is 1.5 minutes of developing right? For comparison, Polaroid says its real film takes about 10 to 15 minutes in colour and 5 to 7 in black and white. (https://support.polaroid.com/hc/articles/115012396647)
- Is there a limit on shots, like a real film pack?
- Are the photos private, or can they be shared?
- Keep the shutter click sound?

## Next step

- Build the Android app with Claude Code and try it on the phone.
