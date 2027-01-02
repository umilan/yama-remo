# Android kiosk app — changelog

## 1.77 (versionCode 101)
- Spotify no longer gets stuck:
  - One kept-open connection to Spotify (HTTP keep-alive) instead of a new secure connection
    for every request. On the tablet each new connection costs seconds (the bundled TLS does the
    key exchange in plain Java), and starting a playlist takes about ten requests.
  - Every Spotify action runs on its own, and a newer one cancels the older: tapping again or
    choosing another tab no longer waits behind a slow request.
  - Before it presses play, the app checks that the speaker is still on Spotify. If it was
    switched meanwhile (e.g. AirPlay from a phone), Spotify isn't started and the speaker stays
    where it is.
  - Shows what it is doing ("Waiting for the speaker to appear in Spotify… 3/8"), and the
    Diagnostics log records how long each Spotify action took.
- Settings → Restart: "Reboot the tablet". Android lets an app restart the tablet only when
  the tablet is rooted (or the app is a system app); otherwise the button says so and what to do
  instead.

## 1.76.1 (versionCode 100)
- Fix: the app crashed when the Spotify page opened ("MusicCast Remote has stopped"). One layout
  call on the new page exists only from Android 4.4; the tablet has 4.2.
- New release check: `release.sh` now runs `tools/api-check.py` before it publishes. It looks
  up every Android method the built app calls in Android 4.2's own classes, and stops the
  release if one is missing.

## 1.76 (versionCode 99)
- Spotify page in the app's own style instead of Android's grey pop-up: full screen and black,
  with the app's fonts, rounded dark tiles, and an ✕ in the corner like Settings. The system bars
  stay hidden.
  - Liked Songs is the amber tile; artists have a slightly lighter tile.
  - Songs show the song name with the artist below in gray.
  - The search field, Search, Speak and Library sit in the title row.
- Back closes the Spotify page.

## 1.75.1 (versionCode 98)
- Fix: the Spotify tab showed "Spotify not reachable (TlsNoCloseNotifyException…)". Spotify's
  API servers close the connection without TLS's closing message; the bundled TLS took that
  as an error although the whole reply had arrived. The end of the connection now ends the
  reply, and the reply's length is checked against Content-Length instead.

## 1.75 (versionCode 97)
- Short tab names when space is tight: a tab whose name doesn't fit at the normal text size
  shows a short name instead of shrinking all tabs: Bluetooth → BT, Optical → Opt,
  AirPlay → Air, Spotify → Spot (also Coax, L1–L3, Link, …). Tabs that fit keep their full name.

## 1.74.2 (versionCode 96)
- Fix: after connecting Spotify there was no Spotify tab (it isn't one of the default tabs).
  Once Spotify is connected, the Spotify tab is added by itself, once; it can still be removed or
  moved in Settings → Tabs. If all 7 tabs are taken, it replaces the last one.

## 1.74.1 (versionCode 95)
- Fix: connecting Spotify failed with "SSL handshake aborted … handshake failure". Spotify's
  servers refuse Android 4.2's own TLS (it has no AES-GCM ciphers). The Spotify calls now use a
  bundled TLS 1.2 (Spongy Castle 1.58 in `android/libs/`, ECDHE with AES-GCM or ChaCha20), with
  the certificate chain checked against the system's and the bundled root CAs, and the host name.
  The APK is about 1 MB bigger.

## 1.74 (versionCode 94)
- Spotify voice search: a "Speak" button next to Search in the Spotify picker. It uses Android's
  speech recognition (the Google app) and is shown only when the tablet has it. What you say goes
  into the search field and the search runs; tap a result to play it.

## 1.73 (versionCode 93)
- Spotify search: the Spotify picker has a search field for songs and artists (up to 4 artists
  and 10 songs per search). A song plays on with the rest of its album, in order; an artist
  plays that artist's music, shuffled. "Library" goes back to Liked Songs and playlists.

## 1.72 (versionCode 92)
- Spotify without a phone: the Spotify tab opens a picker with Liked Songs and your playlists.
  Tap one and the tablet turns the speaker on, switches it to Spotify, and plays it shuffled
  (Liked Songs: 100 songs from all over the list). Uses the Spotify Web API (Premium needed).
- Settings → Spotify: one-time connection, done on a phone. The tablet shows an address to open
  on the phone; that page explains how to create a free Spotify developer app and logs in.
  The tablet's own browser can't open Spotify's login (no TLS 1.2 on Android 4.2), so the login
  goes from Spotify via `android/spotify-callback.html` (on githack) back to the tablet.
- Settings → Spotify also picks which Spotify device is the speaker (automatic: the same name).
- Add the Spotify tab under Settings → Tabs if you don't have it yet.

## 1.71 (versionCode 91)
- Settings: new RESTART section (after Backup).
  - "Kill and restart the app": saves the settings, ends the app's process and starts it again
    about a second later.
  - "Hard reset: erase all settings and restart": back to a fresh install (speaker IP, PIN,
    stations, brightness, …). Tap twice to confirm; the second tap must come within 5 s.

## 1.70.2 (versionCode 90)
- Fix: Settings crashed on Android 4.2 (since 1.69). The new checkbox drawing got an empty state list
  from Android 4.2 while the checkbox was being set up (NullPointerException in CheckDrawable).

## 1.70.1 (versionCode 89)
- Settings crashed on the tablet (Android 4.2) when opened; it doesn't happen on Android 5 or 14, so
  the cause isn't known yet. Now any error while opening, laying out or drawing Settings is caught
  and shown on a plain page with the error details and Close / Check for updates / Leave kiosk,
  instead of closing the app.
- After the app stops unexpectedly, the next start shows the reason once (from the diagnostics log).

## 1.70 (versionCode 88)
- Settings save immediately: every change is stored a moment after the touch or typing ends, on every
  page (Brightness too). No more lost changes when settings close by themselves after 5 minutes.
  - Brightness: the auto brightness follows a changed curve, source or extra dim right away.
  - X (or Back, or 5 minutes idle) now just closes and applies what needs it: new font or tabs rebuild
    the screen, a new speaker IP reconnects, text size, layout options.
  - "Cancel" is gone from the sidebar (there is nothing left to cancel).
  - An incomplete speaker IP is still not saved; X shows why under the field (the rest is saved).
- Settings are also saved when the app is paused or settings close another way (Leave kiosk, Update now).

## 1.69.1 (versionCode 87)
- Extra dim edge bar (left/right edge on the live screen and the clock): the white part now fills from
  the bottom and shows the light that is left, like a brightness slider. Dragging down shrinks it.

## 1.69 (versionCode 86)
- No more Holo blue on the settings controls:
  - Sliders: the filled part of the line and the knob are white (UI white); the grey track stays.
    Applies to every slider (was only Extra dim).
  - Checkboxes: drawn in the app's colours, a white box with a yellow (accent) tick. Dimmed when disabled,
    a faint fill while pressed.

## 1.68.1 (versionCode 85)
- Fix: settings page titles ("General", "Brightness", …) were drawn as small grey body text instead of
  the large bold heading. The PIN page is titled "PIN" (was "Pin").
- Screenshots of every screen in `android/screenshots/`, rendered from the real app by
  `android/tools/screenshots/run.sh` (Robolectric + a fake speaker).

## 1.68 (versionCode 84)
- Settings without pop-ups; everything opens on the page:
  - PIN: its own settings-style page with the keyboard up (no Leave kiosk before the PIN).
  - Find speaker: the speakers found (or "none found") list under the button; tap one to use it.
  - Speaker IP not valid: the reason shows under the IP field and Settings jump to that page.
  - Font: the list opens under the button, each name in its own font.
  - Tabs: tick/order list under the button, the summary updates live (saved with X).
  - Wake-up time and Auto-off time: big HH:MM with − / + (hours, 5-minute steps).
  - Wake-up station: list under the button.
  - Check for updates: result under the button, with "Update now" when there is one.
  - Export / Import settings: result line under the buttons.
  - (i) buttons open their explanation below the control.

## 1.67.1 (versionCode 83)
- Extra dim works with Auto brightness off too: then it is always on at its set strength (slider or
  edge gesture), on top of Android's own brightness.

## 1.67 (versionCode 82)
- Edge gesture for extra dim: drag up/down along the left or right edge (outer tenth of the screen) to
  set the extra dim; down = darker. Works on the live screen and the clock (also with the speaker off).
  A white bar at that edge shows the level; the screen shows it at full strength while dragging and
  for 1.5 s after. Volume swipes keep the rest of the screen.
- The extra-dim slider in Settings → Brightness is white.

## 1.66 (versionCode 81)
- Settings → Diagnostics shows the log directly on the page (status lines, then events, newest first),
  with Refresh and Clear log buttons. No more pop-up.

## 1.65 (versionCode 80)
- Extra dim: darker than the backlight minimum. A black layer over the whole app, set with a new
  full-width slider under the chart (Settings → Brightness, 0–85 %, default 0 = off). Full strength at
  the chart's dark-room point, fading out towards the bright point. Moving the slider previews it at
  full strength for 1.5 s; the Test follows it live too.

## 1.64.1 (versionCode 79)
- Fix: Test on the Brightness page did nothing visible (and the chart's live room-light line never
  moved): opening Settings dropped the links to the chart and test controls it had just built.
- Brightness page fits one screen without scrolling: the chart on the left (sized to the screen), and
  beside it Auto brightness, the Sensor | Camera switch, Test and the live reading.
- All explanations moved behind round (i) buttons; values of a point are shown while dragging it.

## 1.64 (versionCode 78)
- Settings → Brightness: a Test button beside the chart. For 60 s the app reads the room light several
  times a second (the camera stays on, exposure locked after it settles), shows the live value and the
  resulting screen %, moves the grey line, and the screen follows the curve as currently dragged
  (unsaved). Works for the light sensor and the camera; stops on tap, after 60 s or when Settings close.
- Clear two-way switch "Measure the room light with: Light sensor | Front camera"; an option the tablet
  doesn't have is greyed out. Each source keeps its own points on the chart.
- The Brightness page holds only brightness; the volume limit moved to a new "Volume" page.

## 1.63 (versionCode 77)
- New Settings section "Sleep": switches the speaker off after a set time (default 60 min, 15–240)
  without activity, then shows the plain clock (tabs and footer hidden).
- Activity = music playing, a new song or station info, a power or source change, or a touch on the
  tablet. AirPlay/Bluetooth/Spotify etc. count as idle when nothing plays and no song info arrives.
- AUX and Optical are never switched off (the speaker can't report whether sound comes in).
- Logged in Diagnostics as "SLEEP".

## 1.62 (versionCode 76)
- Settings → Brightness: the curve chart comes first, right under the title, with its values; then
  the explanation, the live reading and the switches.
- Info box "Android's own brightness settings": names the tablet model and whether it has a light
  sensor (or uses the front camera), explains that the app's brightness overrides Android's while it is
  on screen, and recommends: Automatic brightness off with the slider at ~50 %, any Sleep value,
  Daydream off, power-saving modes that limit brightness off.

## 1.61 (versionCode 75)
- Settings → Brightness: the five sliders are replaced by a square curve chart, like curves in image
  editors. X = room light (dark → full light; light-sensor lux on a log scale), Y = screen brightness
  (1–100 %). Drag the left point (dark room) and the right point (full light); the line between them
  is the brightness curve, flat beyond the points. A grey line and dot show the room light now, live.
  The values are shown under the chart.
- The separate text dimming is gone: text stays fully bright, only the screen brightness changes.

## 1.60 (versionCode 74)
- Auto brightness replaces night mode: the screen backlight follows the room light continuously
  between a minimum (dark room, default 5 %) and a maximum (bright room, default 100 %). Two
  reference readings set where "dark" and "bright" are (light sensor: 5 / 300 lux on a log scale;
  camera: 40 / 150). Text brightness follows too, from its dark-room value up to 100 %. Readings are
  smoothed and small changes ignored, so it doesn't flicker. Auto off = system brightness.
- Settings: the room-light controls are now their own sidebar section, "Brightness" (they were
  inside Advanced), with sliders for min and max brightness and both reference readings, and the
  live reading with the resulting brightness.

## 1.59 (versionCode 73)
- Settings → General starts with the update controls: "Check for updates now" on top, then the
  update URL field; the speaker IP and the rest follow below.

## 1.58.1 (versionCode 72)
- Fix: with a large clock the line under it (now playing / date) was cut at the bottom. When clock
  and line don't fit, the gap first shrinks to a small minimum, then the clock moves up into the
  empty space above its digits; the line under the clock always stays whole.

## 1.58 (versionCode 71)
- Settings close by themselves after 5 minutes without a touch and the live screen returns. Unsaved
  changes are dropped (like Cancel); ✕ or Back still save. Every touch restarts the 5 minutes.

## 1.57 (versionCode 70)
- Clock without safe limits: it scales with the text size all the way to 400 % (100 % = 70 % of the
  largest size that fits), even beyond the screen; an oversized clock stays centred and is cut at
  the edges instead of showing "14:…".
- ADVANCED: "Keep the clock inside the screen" (off by default) brings back the limit.

## 1.56.2 (versionCode 69)
- Fix: pinching above 100 % didn't make the clock bigger (it already filled the height at 100 %).
  The clock is now 70 % of the largest size that fits at 100 % text size, grows with the pinch and
  reaches the full size at about 143 %.

## 1.56.1 (versionCode 68)
- The space between the clock and the line under it (now-playing info or date) is one line height
  of that line.

## 1.56 (versionCode 67)
- All tabs use the same text size, and all action captions use the same size: each group takes the
  size of the label that needs the most shrinking to fit. Recomputed when the text size, font,
  tabs or layout change.

## 1.55 (versionCode 66)
- Less space between the clock and the line under it (date or now-playing): the line moves up into
  the clock's empty descent space, leaving a small gap; the clock gets that room to grow.
- Text size up to 400 % (pinch, settings slider and field).
- Tab and action-row labels shrink to fit instead of being cut ("AirPla", "Optica" at large sizes).

## 1.54 (versionCode 65)
- Double-tap the song area: clock view on the playing screen. The big time replaces the song rows and
  the date row shows the now-playing info ("Song – Artist", or messages like Muted / Volume 34).
  Double-tap again for the song view; the choice is remembered. Single tap still shows/hides the
  action row; tabs, action row and volume stay.
- Double-tap no longer resets the text size (use pinch or Settings → Advanced → Reset to 100 %).

## 1.53 (versionCode 64)
- Settings are a full-screen page in the app's style instead of a system dialog: black background,
  a sidebar with the sections (General, Advanced, Room light, Wake-up radio, Auto-off at night,
  Diagnostics, Backup) and the selected section on the right.
- Bigger controls: text 19–24 sp, buttons/checkboxes/fields at least 64 dp tall, sliders with larger
  touch areas, all in the chosen app font.
- The ✕ in the top-right corner is always visible and saves & closes (the tablet's Back button does
  the same); "Cancel" and "Leave kiosk" are at the bottom of the sidebar. An invalid IP keeps the
  page open with a message. Swipe and pinch gestures are off while settings are open.

## 1.52 (versionCode 63)
- Diagnostics (ADVANCED → DIAGNOSTICS → "Show diagnostics log"): app/Android/device, speaker state,
  push events, connection health, room light, and the last 300 events, newest first: app start,
  connection lost/restored (with the error), speaker moved to a new IP, update checks, downloads,
  wake-up, auto-off, night mode, radio switch failures and crashes (with the cause). Kept in a file,
  so it survives restarts and crashes. Text is selectable; "Clear log" empties it.
- Code: pure text logic moved to `TextLogic.java` with 44 unit tests (`android/run-tests.sh`);
  `release.sh` runs them before every build and stops on a failure.
- Repository: only the newest 10 APKs are kept in `android/releases/`.

## 1.51 (versionCode 62)
- Choose the tabs: Kiosk settings → "Tabs: …" lists the inputs the speaker reports (system/getFeatures);
  tick up to 7 and order them with ▲ ▼. Applied on Save.
- Auto-off at night (ADVANCED → AUTO-OFF AT NIGHT, off by default): if the speaker is still on at the
  set time (default 01:00), it is switched to standby, once a night.
- Radio favourites from the tablet: the station grid offers "Save current station" when the playing
  station isn't a favourite yet (stored on the speaker in the first free favourite slot), and a
  long-press removes a favourite (if the speaker's firmware allows it; otherwise it says so).

## 1.50 (versionCode 61)
- Wake-up radio (ADVANCED → WAKE-UP RADIO, off by default): at the set time (optionally weekdays
  only) the speaker turns on, unmutes, switches to Radio with the chosen favourite (or the last
  station) and raises the volume step by step to the wake-up volume over 0–15 minutes. Touching the
  volume stops the ramp. Fires once a day, up to 5 minutes late if a check was missed.
- Volume limit (ADVANCED, 1–100 %, default 100 %): the tablet never sets the volume above it;
  "· limit" shows when it is reached, and the dots above the limit are drawn fainter. Volume set
  higher from elsewhere can still be turned down.
- Settings backup (ADVANCED → BACKUP): export all settings to `yamaremo-settings.json` on the
  tablet's storage and import them again (e.g. after a reinstall or on a second tablet).

## 1.49 (versionCode 60)
- Radio station picker: tap the Radio tab while on Radio to get a grid of the saved stations
  (favourites); the playing one is highlighted, tap another to switch.
- Album art / station logo as a blurred, dimmed background behind the playing screen. ADVANCED:
  on/off (on by default) and "Background visibility" (5–80 %, default 35 %).

## 1.48 (versionCode 59)
- Auto-dim from room light (ADVANCED → ROOM LIGHT, on by default): night mode lowers the screen
  backlight (default 5 %) and the text brightness (default 50 %) when the room is dark, with a 1.5 s
  fade; it switches back with a margin so it doesn't flicker.
- Light comes from the light sensor if the tablet has one; otherwise from the front camera: one tiny
  frame per minute, averaged in memory and discarded (can be turned off). Settings show the current
  reading so the "night below" threshold can be set by comparing.

## 1.47 (versionCode 58)
- Speaker discovery: "Find speaker on this Wi-Fi" in settings lists the MusicCast speakers found by
  SSDP (UPnP), or by a quick scan of the local network if nothing answers, with name and IP.
- Follows the speaker: the app remembers the speaker's device id; when it can't be reached, it
  searches the network (at most once a minute) and switches to the speaker's new IP by itself.
- Push updates: requests subscribe to the speaker's event notifications (UDP port 41100), so changes
  made elsewhere (phone, buttons) show up immediately. While events arrive, the regular status check
  slows down from every 3 s to every 10 s.

## 1.46 (versionCode 57)
- Clock screen: hiding the tabs and footer (tap on the clock) now releases their space, so the clock
  and date can grow into it (about 50 % more height for the clock at large text sizes). The clock
  re-fits when they are shown or hidden.

## 1.45.1 (versionCode 56)
- Fix: the clock barely grew when scaling text up, because the date grew too and took its space.
  Above 100 % the date now keeps its size and the clock may use up to 98 % of the width; it is still
  limited by the screen height.

## 1.45 (versionCode 55)
- Settings: sliders next to the number fields, synced both ways: text size (60–200 %), hide playback
  controls after (1–120 s), "not connected" after (1–20 failed checks). The fields stay; larger
  values can still be typed.

## 1.44 (versionCode 54)
- Text size goes up to 200 % (was 160 %), by pinch or in settings. Song, artist, clock and date
  still shrink to fit the screen.

## 1.43 (versionCode 53)
- Swipe direction back to: swipe left = next, swipe right = previous. The slider still follows the
  finger (on "next" the old song leaves to the left and the new one comes in from the right).

## 1.42.1 (versionCode 52)
- Fix/diagnostics for switching radio stations:
  - Favourites are read fresh from the speaker on every Prev/Next station (were cached 10 min).
  - The playing station is matched to a favourite more loosely (ignoring case, location,
    underscores and punctuation), so Next doesn't land on the station already playing.
  - The speaker's answer to the switch is checked; a refusal shows "Speaker refused … (code N)".
  - Messages: "Next station 2/5", "Only one saved station…", "Couldn't read saved stations…".
  - ADVANCED connection info lists the radio favourites the speaker reports.

## 1.42 (versionCode 51)
- Messages triggered by gestures (swipe up/down/left/right, pinch, double tap) are shown in the
  accent colour, the amber used for Muted, on both lines. The colour is one constant, `C_ACCENT`
  in `MainActivity.java`.

## 1.41 (versionCode 50)
- Slider animation for horizontal swipes: the now-playing text follows the finger; past 60 dp it
  slides out in that direction and the new one slides in from the other side (showing "Next" /
  "Tuning in…" until the speaker reports the new song). Short swipes spring back; inputs without
  tracks move only a little, with resistance.

## 1.40 (versionCode 49)
- Swipes work on the whole playing screen, not only the song area: drag up/down = volume, swipe
  right/left = next/previous. Once a finger has moved ~16 dp the swipe takes over and the button
  it started on is released without being pressed; plain taps work as before.
- Exception: dragging on the volume dots still sets the volume directly. No swipes on the clock screen.

## 1.39 (versionCode 48)
- Swipe direction swapped: swipe right = next (track or radio station), swipe left = previous.

## 1.38 (versionCode 47)
- Pinch out / in anywhere scales all text (60–160 %), live, with "Text size 120 % / (pinching)".
- Double-tap the song area resets the text size to 100 %. A single tap there still shows/hides the
  action row, now after the double-tap window (~0.3 s).
- ADVANCED: "Text size (%)" field with "Reset to 100 %".

## 1.37 (versionCode 46)
- Clock screen footer (Settings · version · IP) sits on the bottom edge of the app area instead of
  centred in its row; with "Hide navigation buttons" on, that is the very bottom of the screen.

## 1.36 (versionCode 45)
- Swipe volume is asymmetric: up 1 step per 16 dp of finger movement (slower), down 1 step per 5 dp
  (over 3× faster), so the volume can be pulled down quickly.

## 1.35 (versionCode 44)
- Messages triggered by a swipe explain themselves in the artist row: "Volume 34 / (swiping up)",
  "Next / (swiping left)", "Next station / (swiping left)" on Radio. The artist returns with the song.

## 1.34 (versionCode 43)
- Eight more fonts in the picker: Scada, Schibsted Grotesk, Schoolbell, Secular One, Sekuya,
  Shadows Into Light Two, Shantell Sans, Share Tech. ("Shantel Sans" is spelled Shantell Sans.)
- Schoolbell and Share Tech lack some Slovak letters (č ď ľ ň ŕ ť…), Shadows Into Light Two lacks ď;
  Android draws those letters in its own font.
- `android/tools/make_fonts.py` now builds all fonts from a list; Schoolbell is Apache-2.0 licensed
  (`assets/fonts/APACHE-2.0.txt`), the others OFL.

## 1.33.1 (versionCode 42)
- Fix: with tall fonts (e.g. Rounded Mplus 1c) the date under the clock was cut off. The clock size
  is now computed from the chosen font's real line heights so clock, gap and date always fit;
  the song/artist rows get the same check.

## 1.33 (versionCode 41)
- ADVANCED option (Android 4.1–4.3, off by default): "Hide navigation buttons". The Home/Back/Recent
  bar is hidden; Android brings it back on the next tap (that tap doesn't reach the app), and the
  app hides it again after 3 s. The layout no longer jumps when the bar comes and goes.

## 1.32 (versionCode 40)
- Font picker in Kiosk settings ("Font", each option shown in its own font). Choices: Default
  (Roboto), Roboto Flex, Russo One, Saira, Rounded Mplus 1c, Rubik One. Applies to all text after Save.
- Fonts come from Google Fonts (SIL Open Font License) and are bundled in the app, subset to
  Latin incl. accented letters (about 620 KB in total); variable fonts are instanced to real
  Regular and Bold. Licences in `assets/fonts/OFL.txt`. Add a font: put the .ttf files in
  `android/assets/fonts/` and add a row to `Fonts.java`.

## 1.31 (versionCode 39)
- Swipe gestures on the song area (playing screen):
  - Drag up / down: volume up / down, one step per 10 dp ("Volume 34" shows while dragging).
  - Swipe left: next (next station on Radio); swipe right: previous.
  - A plain tap still shows/hides the action row.
- ADVANCED checkbox "Swipe gestures on the song area" (on by default).

## 1.30 (versionCode 38)
- Clock screen footer centred as one line, "Settings · v1.30 · IP 192.168.1.13", all in the same
  style (20 sp bold, 50 % white). Each part stays tappable; Update stays amber and a lost
  connection red.

## 1.29 (versionCode 37)
- Dimmed text back to 50 % of the active white: inactive tabs, footer (Settings, version, IP),
  Shuffle/Repeat when off, radio station name. Empty volume dots unchanged.

## 1.28 (versionCode 36)
- "Check for updates now" shows "Checking for updates…" in the button itself (disabled while it
  runs) instead of a small toast.
- Releases are published in two commits so `version.json` points at the APK by commit id on jsDelivr;
  that link is never stale (jsDelivr kept serving 1.23 for `@main` even after clearing its cache).

## 1.27 (versionCode 35)
- Clock screen: a single tap on the time/date fades the tabs and the footer out or back in
  (0.25 s); the clock stays in place. Double-tap still opens settings. Turning the speaker on
  brings the tabs back.
- Footer shows the app version in the middle (dimmed); tap it to check for updates. When an
  update is waiting, the amber "Update x.y" takes its place.

## 1.26.1 (versionCode 34)
- Fix: "Download failed: SSL handshake failure" when updating. The APK download now tries every
  source in turn (jsDelivr HTTPS, jsDelivr HTTP, githack, GitHub) and asks jsDelivr to fetch the
  new APK fresh first. Android checks the APK signature before installing, so HTTP is safe.

## 1.26 (versionCode 33)
- Crossfade when switching between the playing screen and the clock (speaker on/off): the content
  below the tabs fades out in 0.18 s and the other screen fades in over 0.28 s. The tabs stay put.

## 1.25 (versionCode 32)
- Follower mode (ADVANCED, on by default) for when a phone controls the speaker too:
  - The speaker's reported power, source and volume always win; the 8 s grace after power/source
    changes is off, and the hold after a volume change is 0.6 s instead of 2.5 s.
  - Play and Pause are sent as separate commands based on what the speaker reports, instead of a
    toggle that could undo a change just made on the phone.
- Note: the app never sends commands on its own; besides taps it only reads status every 3 s.

## 1.24 (versionCode 31)
- "Check for updates now": when a newer version exists, the dialog has an "Update now" button that
  downloads it and opens the installer right away ("Later" closes it).

## 1.23 (versionCode 30)
- Song title row in full white (was dimmed); the artist stays white.

## 1.22.1 (versionCode 29)
- Fix: no tab was highlighted when the speaker plays from a source without a tab (Spotify, Server,
  USB, TIDAL…). A white tab with that source's name now appears before OFF while it's active.
- Readable names for the speaker's other inputs.

## 1.22 (versionCode 28)
- Updates: the app bundles 23 current root CA certificates (Let's Encrypt ISRG, Google GTS, DigiCert
  G2/G3, Sectigo/USERTrust, Amazon, GlobalSign…) and trusts them in addition to Android 4.2's own
  list, for update checks only. This fixes "Trust anchor for certification path not found" when
  clearing jsDelivr's cache, so jsDelivr serves the current version.
- Speaker IP is checked on Save: an incomplete address like "192.168.13" is rejected with a message.
- ADVANCED connection line shows the last network error (timeout, host unreachable, HTTP code).

## 1.21.1 (versionCode 27)
- First setup: the speaker IP field is prefilled with 192.168.1.13; tap Save to use it.

## 1.21 (versionCode 26)
- Volume row placed so the space above it (below the action-row captions) equals the space below it
  down to the physical screen edge, counting the navigation bar Android 4.x can only dim. On the
  A3000 the dots sit about 12 dp from the bottom of the app area instead of 24 dp. Touch areas are
  unchanged.

## 1.20 (versionCode 25)
- Update check asks every source and takes the highest version, so one stale cache can't hide
  an update. New first source: raw.githack.com (GitHub mirror that caches only minutes).
- "Check for updates now" shows a dialog with the installed version and what each source answered
  (version or error), plus whether clearing jsDelivr's cache worked.
- Shorter network timeouts for update sources, so a dead source doesn't stall the check.

## 1.19.1 (versionCode 24)
- "Check for updates now" reports what it saw: installed version, the version on the server, which
  source answered, and whether clearing jsDelivr's cache worked.

## 1.19 (versionCode 23)
- Inactive tabs in the top row (sources and OFF) dimmed to 25 % of the active white.

## 1.18 (versionCode 22)
- The top (song) row carries short messages; the artist row always shows the artist:
  - "Muted" (amber) while muted; "Unmuted" briefly when unmuting.
  - "Volume 34" for 1.5 s whenever the volume changes (−/+, dots, hardware keys), with "· max" at
    the top and "· muted" while muted.
  - "Shuffle on/off", "Repeat all/one/off".
  - Radio notices ("No saved stations…", "Couldn't switch to …") instead of pop-up toasts.

## 1.17 (versionCode 21)
- Tapping the now-playing area toggles the action row: hides it right away when visible, shows it
  when hidden. Works even with auto-hide switched off. Touches elsewhere still only show it.

## 1.16 (versionCode 20)
- Radio: Prev/Next ("Prev station" / "Next station") step through the radio stations saved as
  favourites (presets) in the MusicCast app, wrapping around at the ends. Stepping starts from the
  station that is playing when it's one of the presets.
- "Tuning in… <station>" while the new station starts, instead of the previous station's song.

## 1.15 (versionCode 19)
- Faster updates:
  - Before every check the app asks jsDelivr to drop its cached `version.json` (purge), so a new
    version shows up right away instead of up to 12 hours later.
  - `version.json` now points at the per-version APK (`releases/yamaremo-kiosk-x.y.apk`), so a stale
    cached APK can't be downloaded.
  - Automatic check every hour, also while the app stays in front (before, it only ran when the
    app came back to the foreground, which almost never happens in kiosk mode).

## 1.14 (versionCode 18)
- Colours swapped while a song plays: artist in full white, song title dimmed grey.

## 1.13 (versionCode 17)
- ADVANCED checkbox "Hide playback controls when not touched" (on by default) to switch auto-hide
  on or off; the seconds field below it is greyed out while it's off.

## 1.12.1 (versionCode 16)
- Fix: opening settings no longer focuses the IP field and pops up the keyboard; it opens only when
  you tap a field.

## 1.12 (versionCode 15)
- Radio playing without song info (the station sends "-") shows "No track info" with the station
  name below, instead of a lone "-" and "Radio". Any title without letters or digits counts as no info.
- Radio song without an artist: the station name takes the artist row instead of "Radio".

## 1.11 (versionCode 14)
- When the action row fades out, the now-playing text slides down to the middle of the freed space;
  it slides back up when the row returns.

## 1.10 (versionCode 13)
- Radio station names without the trailing location: "Rádio_FM (Bratislava/Slovak)" → "Rádio_FM".
  ADVANCED checkbox "Hide location in radio station names" (on by default).
- Radio titles like "Gabriels-Blood On My Hands" (dash without spaces) are split into artist and
  song when the text has exactly one dash.

## 1.9 (versionCode 12)
- Far fewer false "not connected" screens:
  - The screen switches to "not connected" only after 3 failed checks in a row (about 10 s);
    configurable in ADVANCED. A failed command no longer flips the screen on its own.
  - Failed status checks are retried once right away (read-only requests only).
  - Timeouts raised to 4 s connect / 6 s read.
  - HTTP keep-alive off (Android 4.x reuses dead pooled connections).
  - Wi-Fi held in high-performance mode while the app is in front (no Wi-Fi power saving).
- ADVANCED shows connection health: failed requests, the longest run of failed checks, last failure.
- Note: the app never sends standby on its own; only the OFF tab does.

## 1.8 (versionCode 11)
- Contextual messages instead of "Not playing":
  - "Turning on…" for up to 8 s after switching the speaker on.
  - "Switching to Radio…" (etc.) for up to 8 s after picking another source.
  - Radio: "Tuning in…" with the station while a stream starts; "<station> – Stopped, tap Play to
    resume"; "Choose a station in the MusicCast app" when no station is known.
  - AirPlay: "Waiting for AirPlay – choose this speaker on your iPhone, iPad or Mac".
  - Bluetooth: "Waiting for Bluetooth – connect your phone to the speaker".
  - "Paused" when paused without song info.
- After switching on/off or changing source, a status poll that still reports the old state no
  longer flips the screen back for 8 s.

## 1.7 (versionCode 10)
- Action row is now Prev · Shuffle · Settings · Pause · Mute · Repeat · Next.
  Settings opens the settings (PIN if set); Mute toggles mute and turns amber ("Unmute") while muted.
- AUX / Optical / USB: the action row stays, showing only Settings and Mute in their usual places.

## 1.6 (versionCode 9)
- Playback controls row (Prev / Shuffle / Pause / Repeat / Next) fades out after 10 s without a
  touch and keeps its space, so nothing jumps. Any touch brings it back; a tap on the hidden row
  only reveals it and doesn't press a button.
- ADVANCED setting "Hide playback controls after (seconds, 0 = never)".

## 1.5 (versionCode 8)
- Volume bar sits closer to the bottom edge: the bottom row is 48 dp instead of 88 dp.
- New ADVANCED section in settings with "Volume bar without bottom padding" (on by default);
  turn it off to get the previous spacing back.

## 1.4 (versionCode 7)
- Song and artist always on separate rows. For Radio, the combined "Artist - Song" text from the
  station is split (separators ` - `, ` – `, ` — `, ` ~ `, ` | `), and the station name is shown
  small underneath. Without a separator, the whole text is the song.

## 1.3.2 (versionCode 6)
- "Net Radio" tab renamed to "Radio".

## 1.3.1 (versionCode 5)
- Fix: update check failed on Android 4.2 with "SSL handshake aborted … unsupported protocol".
  The app now opens HTTPS connections itself with TLS 1.2/1.1/1.0 and SNI, and doesn't fall
  back to SSLv3.
- Update sources tried in order: jsDelivr, GitHub raw, plain-HTTP jsDelivr. An empty update URL
  (or the old GitHub default) means automatic. When every source fails, the error lists each one.

## 1.3 (versionCode 4)
- New minimal black design: text source tabs with OFF at the top, big centred track and artist,
  outline transport icons with captions, dotted volume bar (one dot per step).
- Shuffle and Repeat controls (Repeat cycles off → all → one).
- Speaker off: big clock with uppercase date; Settings, update and speaker IP along the bottom.
- Double-tap the clock (or tap Settings) to open settings.
- USB tab and Mute button removed; muted state shows as amber dots and artist line.

## 1.2 (versionCode 3)
- Self-update: checks `version.json` every 6 hours or on demand, downloads the APK and opens the installer.
- TLS 1.2 enabled on Android 4.1–4.4 for GitHub downloads.

## 1.1 (versionCode 2)
- Big clock and date when the speaker is off or unreachable.
- Sources moved to the bottom; Prev/Play/Next hidden for AUX, Optical and USB.

## 1.0 (versionCode 1)
- First release: power, sources, volume, mute, transport, now playing, kiosk mode (Home app),
  start on boot, PIN-protected admin settings.
