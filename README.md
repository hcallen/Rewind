# Rewind

A lightweight Android TV / Google TV / Fire TV app for watching **Kick, Twitch, YouTube and Rumble** with a remote, all mixed together. It remembers where you stopped in every past stream, lets you watch a stream that's still live from its beginning, and plays up to four live streams at once. The whole app is under 1 MB.

![A past Kick stream with its chat replayed beside it, over the video](docs/screenshots/chat-replay.jpg)

| | |
|---|---|
| ![The home screen: Live now and Past streams from channels you follow](docs/screenshots/home.jpg) | ![Multi-view focus layout playing live streams from Rumble, Kick and YouTube together](docs/screenshots/multiview-focus.jpg) |
| ![Adding a second stream directly over a full-screen live stream](docs/screenshots/add-stream.jpg) | ![Multi-view options: layout, saved line-ups, quality for all streams or just this one](docs/screenshots/multiview-options.jpg) |
| ![Categories browsing live Gaming streams across Kick, YouTube and Rumble](docs/screenshots/categories.jpg) | ![Search results with service filter chips and avatars across Kick, YouTube and Rumble](docs/screenshots/search.jpg) |
| ![Past stream options with Kick chat activity heatmap on the seek bar, speed, and sleep timer](docs/screenshots/heatmap.jpg) | ![Live stream options: watch from the start, add a stream, past streams, live chat, sleep timer, follow](docs/screenshots/live-options.jpg) |
| ![A channel page: live now, follow & groups buttons, and past streams](docs/screenshots/channel.jpg) | ![Phone & computer helper: QR code and address to type, send links, search, enter API keys, and back up Rewind](docs/screenshots/phone.jpg) |

## Features

- **One home screen for every service**: Continue watching, Watch later, Live now (followed channels currently live), Past streams (recent past streams from channels you follow), Following, your follow groups, Recently watched streamers and saved multi-view line-ups mix Kick, Twitch, YouTube and Rumble, with each card marked by its service.
- **Continue watching & Watch later**: every past stream you start is saved with your position, and you can hold OK on any past stream to add it to your **Watch later** queue on the home screen (items automatically clear once finished).
- **Resume or start over**: opening a past stream you've watched before offers to resume or start from the beginning.
- **Watch a live stream from the start**: when a channel is live, choose **From the start** on its page or in the live player. Your place is saved the same way, and skipping ahead goes right up to the newest part of the stream. When the stream ends, Continue watching keeps your place.
- **Speed, catch-up, bookmarks, dim screen, stream info, sleep timer & autoplay next**: adjust playback speed (1×–2×), turn on **Catch up to live** (1.5× until you reach live, then back to normal), save timestamp **Bookmarks** (shown as gold ticks on the seek bar so you can jump back to favourite moments), **Dim screen** for OLED-safe audio-only listening (any key wakes), toggle a live **Stream info** overlay (resolution, fps, bitrate, codec, buffer & live delay), set a **Sleep timer** (15–90 minutes), and automatically queue the channel's next past stream when one ends.
- **Channel zapping**: while watching a live stream full screen, press **CH+ / CH-** or choose **Switch channel** to surf live streams without returning to the home screen.
- **Multi-view**: watch up to four live streams at once, from any mix of services, in **Grid** or **Focus** layout (one large main stream with the rest stacked beside it). Add streams instantly right over a full-screen live stream without interrupting it, pick from Following, Live now, or a search across every service, **mute all streams** in one tap, and **save line-ups** to reopen them together from the home screen, inside multi-view, or by pressing **CH+ / CH-**. The highlighted stream has the sound, quality adjusts automatically to how many streams are on (best with one, 720p with two, 540p with three or four), and you can choose a quality for all streams or for a single one.
- **Live chat, chat replay & heatmap**: show live chat beside live streams, and chat replay beside past Kick and YouTube streams in step with playback (also after seeking). Past Kick streams show a **chat activity heatmap** along the seek bar so you can jump straight to busy moments. Show or hide chat, put Kick chat replay over the video with a clear background, and hide messages that are only emotes or emoji.
- **Following, past streams, follow groups & go-live alerts**: channels you follow appear in **Live now** when streaming and their recent VODs appear in **Past streams** right on the home screen (newest first, with progress bars and time left). Organise followed channels into custom **groups** that each appear as their own row on the home screen, sign in with a code to bring in Twitch and YouTube follows, import a YouTube account's public subscriptions by @handle, and turn on optional go-live pop-up alerts in Settings.
- **Categories & Search**: browse live streams by category or any custom game/topic across every service at once, or search channels by name across all services or filtered to a single service — with **Recent searches** saved for quick repeat lookups.
- **Recently watched**: Rewind keeps track of the last streamers you watched (live, past streams or multi-view) in a **Recently watched** row on the home screen, even if you haven't followed them yet.
- **Phone & computer helper**: open **Phone** and scan the QR code — or open `http://<tv-ip>:13390/rewind` in any browser on your computer or phone (same network) — to type into any box on the TV, send a Kick/Twitch/YouTube/Rumble link to open on the TV, search, paste in API keys on the TV, or download and restore a backup of your follows, groups, positions, settings and saved line-ups.
- **Choose your services**: Settings → Services picks whose streams appear in Continue watching, Live now, Past streams, Following, Recently watched, Categories, search and multi-view.
- **Channel pages**: watch live, watch from the start, follow, manage groups, and browse past streams with progress bars and time left.

## Remote controls

| Where | Button | Does |
|---|---|---|
| Lists | OK | Open |
| Live card | Hold OK | Open the channel page |
| Followed channel card | Hold OK | Options: watch live, multi-view, open channel, groups, unfollow |
| Recently watched card | Hold OK | Options: watch live, open channel, follow, remove, clear history |
| Recent search chip | Hold OK | Options: search again, remove, clear recent searches |
| Past stream card | Hold OK | Options: play from the beginning, add/remove Watch later, mark as watched, forget position, open channel |
| Past stream | OK / Play-Pause | Pause or play |
| Past stream | ◀ ▶ | Seek 10 s (hold for 30 s, then 2 min steps) |
| Past stream | Rewind / Fast-forward | Seek 1 min |
| Past stream | ▲ ▼ | Show progress (chat heatmap on Kick & gold bookmark ticks) |
| Past stream | Hold OK / Menu | Options: ±10 minutes, skip to latest, start over, speed, catch up to live, sleep timer, bookmark spot / jump to bookmarks, dim screen, stream info, chat replay, mark watched, jump to live, add stream |
| Live stream | OK / arrows | Channel bar: + Add stream, From the start, Past streams, Follow |
| Live stream | Hold OK / Menu | Options: add a stream (instantly over the video), switch channel, watch from the start, past streams, live chat, dim screen, stream info, sleep timer, follow |
| Live stream | CH+ / CH- | Zap to the next / previous live stream |
| Multi-view | ◀ ▲ ▼ ▶ | Pick a stream (it gets the sound) |
| Multi-view | OK | Change the picked stream |
| Multi-view | Mute | Mute or unmute all streams |
| Multi-view | CH+ / CH- | Cycle through saved line-ups |
| Multi-view | Hold OK / Menu | Options: put in main view, change/add/remove stream, grid or focus layout, save/load line-ups, quality, mute all, sleep timer, full screen, from the start, follow |
| Multi-view | Back | Carry on with the picked stream full screen |
| Options panel | ▲ ▼, OK | Move, choose; ◀ or Back closes |

## Accounts & API keys

Everything lives under **Settings**:

- **Kick, Rumble and YouTube** work right away without an account.
- **Twitch** and **YouTube** sign-in use a short device code on your phone or computer (or a QR code to scan) to bring in the channels your accounts follow.
- **Import by username**: enter a YouTube @handle to add its public subscriptions.
- **API keys**: Twitch and YouTube sign-in go through the services' official APIs. The easiest way to enter them is from a **computer** (no rebuilding needed):
  1. On the TV, open **Phone** on the home screen (or **Settings → Your API keys → Enter keys from a computer or phone**). Note the address shown under the QR code, e.g. `192.168.1.50:13390/rewind`.
  2. On a computer (or phone) on the same Wi-Fi / home network, open `http://192.168.1.50:13390/rewind` in any web browser (keep Rewind open on the TV while you do this).
  3. Scroll to **Your API keys**, paste the keys straight from the Twitch / Google Cloud console, and click **Save keys**. They are stored only on your TV (and can optionally be included in a backup to copy to another TV).

  If you are building the APK yourself, you can also put them in `~/.config/rewind/keys.properties` outside the repository so they are compiled into the app:

```properties
TWITCH_CLIENT_ID=...
GOOGLE_CLIENT_ID=...
GOOGLE_CLIENT_SECRET=...
GOOGLE_API_KEY=...
```

**Twitch**: at <a href="https://dev.twitch.tv/console" target="_blank" rel="noopener noreferrer">dev.twitch.tv/console</a>, register an application with a **unique name** (do not use just `Rewind` — Twitch requires globally unique app names and rejects duplicates, so pick something like `MyRewindTV` or `<your-username>-rewind`), OAuth redirect URL `http://localhost`, category *Application Integration*, client type **Public**. Copy its Client ID.

**YouTube**: in the <a href="https://console.cloud.google.com/" target="_blank" rel="noopener noreferrer">Google Cloud console</a>, create a project and enable **YouTube Data API v3**. Then:
- *Credentials → Create credentials → API key* gives `GOOGLE_API_KEY` (import by @handle; YouTube lists through the official API).
- *Credentials → Create credentials → OAuth client ID*, application type **TVs and Limited Input devices**, gives `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` (sign in to bring in your subscriptions). On the OAuth consent screen, add your Google account as a test user.

## Installing

On a Fire TV or Android TV with the **Downloader** app, enter the code **8683997** (or open <a href="https://aftv.news/8683997" target="_blank" rel="noopener noreferrer">aftv.news/8683997</a> in any browser). It downloads the latest <a href="https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk" target="_blank" rel="noopener noreferrer">Rewind.apk</a>:

```
https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk
```

Or with adb: `adb install -r Rewind.apk`. New versions install over the old one and keep your follows and places.

## Building

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
