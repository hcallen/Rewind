# Rewind

A lightweight Android TV / Google TV / Fire TV app for watching **Kick, Twitch, YouTube and Rumble** with a remote, all mixed together. It remembers where you stopped in every past stream, lets you watch a stream that's still live from its beginning, and plays up to four live streams at once. The whole app is under 1 MB.

![A past Kick stream with its chat replayed beside it, over the video](docs/screenshots/chat-replay.jpg)

| | |
|---|---|
| ![The home screen: Continue watching and Live now mixing YouTube, Kick and Rumble, each card marked with its service](docs/screenshots/home.jpg) | ![Multi-view focus layout playing live streams from Rumble, Kick and YouTube together](docs/screenshots/multiview-focus.jpg) |
| ![Adding a second stream directly over a full-screen live stream](docs/screenshots/add-stream.jpg) | ![Multi-view options: layout, saved line-ups, quality for all streams or just this one](docs/screenshots/multiview-options.jpg) |
| ![Categories browsing live Gaming streams across Kick, YouTube and Rumble](docs/screenshots/categories.jpg) | ![Past stream options with Kick chat activity heatmap on the seek bar, speed, and sleep timer](docs/screenshots/heatmap.jpg) |
| ![Live stream options: watch from the start, add a stream, past streams, live chat, sleep timer, follow](docs/screenshots/live-options.jpg) | ![A YouTube channel page: live now, with its past streams](docs/screenshots/channel.jpg) |
| ![Use your phone: QR code to type, send links, search, enter API keys, and back up or restore Rewind](docs/screenshots/phone.jpg) | ![Settings: choose which services' streams are shown, accounts, watching options](docs/screenshots/services.jpg) |

## Features

- **One home screen for every service**: Continue watching, Following, your follow groups, saved multi-view line-ups and Live now mix Kick, Twitch, YouTube and Rumble, with each card marked by its service.
- **Continue watching**: every past stream you start is saved with your position, and the home screen lists the ones you haven't finished, most recent first. Choosing one picks up where you left off.
- **Resume or start over**: opening a past stream you've watched before offers to resume or start from the beginning.
- **Watch a live stream from the start**: when a channel is live, choose **From the start** on its page or in the live player. Your place is saved the same way, and skipping ahead goes right up to the newest part of the stream. When the stream ends, Continue watching keeps your place.
- **Speed, catch-up, sleep timer & autoplay next**: adjust playback speed (1×–2×), turn on **Catch up to live** (1.5× until you reach live, then back to normal), set a **Sleep timer** (15–90 minutes), and automatically queue the channel's next past stream when one ends.
- **Multi-view**: watch up to four live streams at once, from any mix of services, in **Grid** or **Focus** layout (one large main stream with the rest stacked beside it). Add streams right over a full-screen live stream without interrupting it, pick from Following, Live now, or a search across every service, and **save line-ups** to reopen them together from the home screen or inside multi-view. The highlighted stream has the sound, quality adjusts automatically to how many streams are on (best with one, 720p with two, 540p with three or four), and you can choose a quality for all streams or for a single one.
- **Live chat, chat replay & heatmap**: show live chat beside live streams, and chat replay beside past Kick and YouTube streams in step with playback (also after seeking). Past Kick streams show a **chat activity heatmap** along the seek bar so you can jump straight to busy moments. Show or hide chat, put Kick chat replay over the video with a clear background, and hide messages that are only emotes or emoji.
- **Following, follow groups & go-live alerts**: channels you follow appear live first. Organise followed channels into custom **groups** that each appear as their own row on the home screen, sign in with a code to bring in Twitch and YouTube follows, import a YouTube account's public subscriptions by @handle, and turn on optional go-live pop-up alerts in Settings.
- **Categories & Search**: browse live streams by category or any custom game/topic across every service at once, or search channels by name on every service together.
- **Use your phone**: open **Phone** and scan the QR code (or visit `http://<tv-ip>:13390/rewind` on the same network) to type into any box on the TV, send a Kick/Twitch/YouTube/Rumble link to open on the TV, search, enter API keys on the TV, or download and restore a backup of your follows, groups, positions, settings and saved line-ups.
- **Choose your services**: Settings → Services picks whose streams appear in Continue watching, Following, Categories, Live now, search and multi-view.
- **Channel pages**: watch live, watch from the start, follow, manage groups, and browse past streams with progress bars and time left.

## Remote controls

| Where | Button | Does |
|---|---|---|
| Lists | OK | Open |
| Live card | Hold OK | Open the channel page |
| Followed channel card | Hold OK | Options: watch live, multi-view, open channel, groups, unfollow |
| Past stream card | Hold OK | Options: play from the beginning, mark as watched, forget position, open channel |
| Past stream | OK / Play-Pause | Pause or play |
| Past stream | ◀ ▶ | Seek 10 s (hold for 30 s, then 2 min steps) |
| Past stream | Rewind / Fast-forward | Seek 1 min |
| Past stream | ▲ ▼ | Show progress (and chat heatmap on Kick) |
| Past stream | Hold OK / Menu | Options: ±10 minutes, skip to latest, start over, speed, catch up to live, sleep timer, chat replay, mark watched, jump to live, add stream |
| Live stream | OK / arrows | Channel bar: + Add stream, From the start, Past streams, Follow |
| Live stream | Hold OK / Menu | Options: add a stream (right over the video), watch from the start, past streams, live chat, sleep timer, follow |
| Multi-view | ◀ ▲ ▼ ▶ | Pick a stream (it gets the sound) |
| Multi-view | OK | Change the picked stream |
| Multi-view | Hold OK / Menu | Options: put in main view, change/add/remove stream, grid or focus layout, save/load line-ups, quality, sleep timer, full screen, from the start, follow |
| Multi-view | Back | Carry on with the picked stream full screen |
| Options panel | ▲ ▼, OK | Move, choose; ◀ or Back closes |

## Accounts & API keys

Everything lives under **Settings**:

- **Kick, Rumble and YouTube** work right away without an account.
- **Twitch** and **YouTube** sign-in use a short device code on your phone or computer (or a QR code to scan) to bring in the channels your accounts follow.
- **Import by username**: enter a YouTube @handle to add its public subscriptions.
- **API keys**: Twitch and YouTube sign-in go through the services' official APIs. You can enter your keys straight on the TV from your phone (**Settings → Your API keys**), or put them in `~/.config/rewind/keys.properties` outside the repository before building so they are compiled into the APK:

```properties
TWITCH_CLIENT_ID=...
GOOGLE_CLIENT_ID=...
GOOGLE_CLIENT_SECRET=...
GOOGLE_API_KEY=...
```

**Twitch**: at [dev.twitch.tv/console](https://dev.twitch.tv/console), register an application with OAuth redirect URL `http://localhost`, category *Application Integration*, client type **Public**. Copy its Client ID.

**YouTube**: in the [Google Cloud console](https://console.cloud.google.com/), create a project and enable **YouTube Data API v3**. Then:
- *Credentials → Create credentials → API key* gives `GOOGLE_API_KEY` (import by @handle; YouTube lists through the official API).
- *Credentials → Create credentials → OAuth client ID*, application type **TVs and Limited Input devices**, gives `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` (sign in to bring in your subscriptions). On the OAuth consent screen, add your Google account as a test user.

## Installing

On a Fire TV or Android TV with the **Downloader** app, enter the code **8683997** (or open `aftv.news/8683997` in any browser). It downloads the latest `Rewind.apk`:

```
https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk
```

Or with adb: `adb install -r Rewind.apk`. New versions install over the old one and keep your follows and places.

## Building

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
