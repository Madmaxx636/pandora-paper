# Changelog

## 1.4.0
- Added casting to Chromecast and other Google Cast devices, from a Cast button on the Playing screen. Needs Google Play services; without them the button isn't shown. Disconnecting brings the song back to the phone, paused.
- Added "Play <station> on Pandora Paper" voice requests.
- The sign-in screen remembers your email and can retry the saved login; if the app started with no connection, it signs in by itself when one appears.
- Back on a settings page returns to the settings list instead of closing the app, and settings pages scroll, so large text no longer pushes options off screen.
- List rows grow with the text size instead of clipping it.
- Picking the station that's already playing carries on with it instead of starting over.
- Sign out and Clear play history now ask first.
- "Tired of this song" is now "Tired of it", and the "Now playing" switch is "Now", so both fit on one line.
- Fixed likes, dislikes and other actions waiting several seconds while cover art was being checked, and capped how long art can delay a song.
- Fixed tapping two stations quickly sometimes starting the first one.
- Fixed the widget's Play button doing nothing when no station was loaded, and the widget ignoring theme and album art changes.
- Fixed possible crashes from a repeated search result or an unreadable saved login.

## 1.3.1
- Fixed liked and disliked songs sometimes showing as unrated in History and Up next. Songs are now matched ignoring bracketed notes like "(Holiday)" or "(Remastered)" and "feat." tails, which Pandora words differently in a playlist and in your rated list. Likes and dislikes are also saved on the device, so they show straight away after a restart, and a station whose list fails to load is tried a second time.
- Share now sends the title, artist, album, station and Pandora's link for the song (when Pandora provides one), not just the title.

## 1.3.0
- Added "Tired of this song" on the Playing screen: Pandora stops playing that song for about a month, and the app skips it. Added a Share button that sends the title and artist.
- Fixed likes and dislikes failing on a song brought back with Replay: Pandora was sent the app's internal id instead of its own track token.
- Playback now restarts by itself when the connection comes back after dropping mid-song.
- The cover-art cache is capped at 300 images instead of growing without limit.
- Updated libraries: Media3 1.6.1, Compose 2025.05.01, Activity Compose 1.10.1, Coroutines 1.10.2.
- Added unit tests for version comparison and song matching.
- Fixed a misplaced comment and a formatting slip in the manifest.

## 1.2.1
- Fixed playback stalling after a long time: Play, Skip and the other controls did nothing until the app was restarted. Pandora's song links expire, so after a long pause the loaded songs could all fail and leave the player stopped. After a playback error the app now restarts the station to fetch fresh songs (up to three tries in a row), and Play or Skip on a stopped player does the same.
- The app now logs back in if Pandora reports an expired partner session, not only an expired user session.

## 1.2.0
- Added a home-screen widget (4x2, resizable) with the song's artwork, title and "Artist · Station", and Dislike, Replay, Play/Pause, Skip and Like buttons that work without opening the app. Tapping the artwork or title opens the app on the Playing tab. It is black on white in the White theme and white on dark otherwise.

## 1.1.2
- The collapsed playback notification now shows Replay, Play/Pause and Skip. Expanding it shows all five buttons: Dislike, Replay, Play/Pause, Skip and Like.

## 1.1.1
- The History list is now per station: it shows only the songs played on the station you're on, and Replay walks back through that station's songs only. The saved history keeps the last 50 songs per station.

## 1.1.0
- The play history is saved between launches (the last 200 songs). Songs from an earlier launch are listed but can't be replayed, because their stream links expire. Sign out clears it, and so does the new Clear play history button.
- Added Volume boost (Off, +3, +6 or +9 dB) under Settings > Audio, which was called Audio quality.
- Added an About page in Settings with the app info, version, account, update settings, Clear play history and Sign out. The Updates page and the Sign out button on the main settings list are gone.
- Rounder buttons in the White and Black themes (full pills instead of 6 dp corners), a pill tab bar, and rounder mini player, banners, search box and covers.

## 1.0.9
- Every song's cover is now checked to actually load. If Pandora's art link is dead, the cover is looked up by artist and title; the station art is used only if that finds nothing too. This fixes songs that still showed the station art in 1.0.8.

## 1.0.8
- Songs that Pandora sends without cover art now get one looked up by artist and title (Apple's public iTunes Search; only the artist and title are sent). The station's art is used only if no cover is found.
- Cover images try more sizes of Pandora's own image (1080, 500, 300 and 130 pixels) before falling back.
- The notification and lock screen use the song's own art before the station's.

## 1.0.7
- Text size now moves in 5% steps (80–200%), with a separate interface size (70–160%) and a Reset sizes button.
- Tapping the playback notification opens the app on the Playing tab.

## 1.0.6
- Fixed the status bar in the White theme.
- Replay now walks back through earlier songs, one per press.

## 1.0.5
- Added a Replay button that plays the last played song.

## 1.0.4
- Fixed unreadable black text on the Black and dark Color themes.

## 1.0.3
- Added a setting for which tab Android Auto opens first (For You or My Stations).
- Station art in the car is cropped to a square.

## 1.0.2
- Android Auto browse screen and controls reshaped after the official app; "My Collection" renamed "My Stations".

## 1.0.1
- Android Auto controls match the official app and show the station name.
- Added in-app updates from GitHub releases.

## 1.0.0
- First release: stations with pinning, search and A–Z sort; station options; now playing with History and Up next; likes and dislikes; Color, White and Black themes with e-ink paging; audio quality, sleep timer, battery and background playback controls; resume of the last station; Quit; Android Auto.
