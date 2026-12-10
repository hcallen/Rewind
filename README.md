# Rewind

A lightweight Android TV / Google TV / Fire TV app for watching **Kick, Twitch, YouTube and Rumble** with a remote, all mixed together. It remembers where you stopped in every past stream, lets you watch a stream that's still live from its beginning, and plays up to four live streams at once. The whole app is under 1 MB.

![A past Kick stream with its chat replayed beside it, over the video](docs/screenshots/chat-replay.jpg)

| | |
|---|---|
| ![The home screen: Continue watching and Live now mixing YouTube, Kick and Rumble, each card marked with its service](docs/screenshots/home.jpg) | ![Multi-view playing four live streams from Kick and Rumble, with the quality on each badge](docs/screenshots/multiview.jpg) |
| ![Multi-view options: change, remove, quality for all streams or just this one](docs/screenshots/multiview-options.jpg) | ![Options for a live stream: watch from the start, add a stream, past streams, follow](docs/screenshots/live-options.jpg) |
| ![A YouTube channel page: live now, with its past streams](docs/screenshots/channel.jpg) | ![Search results from Kick, YouTube and Rumble together](docs/screenshots/search.jpg) |
| ![Signing in to Rumble, with a QR code to type on the TV from your phone](docs/screenshots/phone-sign-in.jpg) | ![Settings: choose which services' streams are shown](docs/screenshots/services.jpg) |

## Features

- **One home screen for every service**: Continue watching, Following and Live now mix Kick, Twitch, YouTube and Rumble, with each card marked by its service.
- **Continue watching**: every past stream you start is saved with your position, and the home screen lists the ones you haven't finished, most recent first. Choosing one picks up where you left off.
- **Resume or start over**: opening a past stream you've watched before offers to resume or start from the beginning.
- **Watch a live stream from the start**: when a channel is live, choose **From the start** on its page or in the live player. Your place is saved the same way, and skipping ahead goes right up to the newest part of the stream. When the stream ends, Continue watching keeps your place.
- **Multi-view**: watch up to four live streams at once, from any mix of services. The highlighted stream has the sound. Add streams from the ones you follow, what's live now, or a search by streamer name on any service. The picture quality adjusts to how many streams are on (best with one, 720p with two, 540p with three or four), and you can choose a quality for all streams or for a single one.
- **Chat replay**: past Kick streams show their chat beside the video, in step with playback, also after seeking. Show or hide it, put it over the video with a clear background, and hide messages that are only emotes or emoji.
- **Following**: channels you follow, live ones first. Follow channels in the app, sign in to bring in the channels your accounts follow, or import a YouTube account's public subscriptions by its @handle.
- **Search** channels by name on every service at once.
- **Choose your services**: Settings → Services picks whose streams appear in Continue watching, Following, Live now, search and multi-view.
- **YouTube with no setup**: live streams, channel pages, past streams and search work straight away; add a Google key or sign in to bring in your subscriptions.
- **Channel pages**: watch live, watch from the start, follow, and browse past streams with progress bars and time left.

## Remote controls

| Where | Button | Does |
|---|---|---|
| Lists | OK | Open |
| Live card | Hold OK | Open the channel page |
| Past stream card | Hold OK | Options: play from the beginning, mark as watched, forget position, open channel |
| Past stream | OK / Play-Pause | Pause or play |
| Past stream | ◀ ▶ | Seek 10 s (hold for 30 s, then 2 min steps) |
| Past stream | Rewind / Fast-forward | Seek 1 min |
| Past stream | ▲ ▼ | Show progress |
| Past stream | Hold OK / Menu | Options: ±10 minutes, skip to the latest point, start over, chat replay settings, mark watched, jump to live |
| Live stream | OK / arrows | Channel bar: From the start, Past streams, Follow, Multi-view |
| Live stream | Menu | Options: watch from the start, add a stream, past streams, follow |
| Multi-view | ◀ ▲ ▼ ▶ | Pick a stream (it gets the sound) |
| Multi-view | OK | Change the picked stream |
| Multi-view | Hold OK / Menu | Options: change, add or remove a stream, quality, full screen, from the start, follow |
| Multi-view | Back | Carry on with the picked stream full screen |
| Options panel | ▲ ▼, OK | Move, choose; ◀ or Back closes |
| Sign-in page | Arrows, OK | Move the pointer, click |

## Accounts

Everything lives under **Settings**:

- **Kick** and **Rumble**: sign in on the site's own page inside the app; the channels you follow are added to Following. To skip typing with the remote, scan the QR code on the sign-in screen: a page opens on your phone, and what you type there fills in the sign-in form on the TV (**Next box** and **Enter** move along and submit). The page only answers while that screen is open.
- **Twitch** and **YouTube**: sign in with a code — the TV shows a short code to enter on your phone or computer, or a QR code to scan.
- **Import by username**: enter a YouTube @handle to add the channels it subscribes to.

Kick, Rumble and YouTube work fully without an account.

## Setup for Twitch and YouTube accounts

Twitch, and signing in to YouTube, go through the services' official APIs. Whoever builds the app registers it once (free); the keys are then built into the app, so people using it just sign in. Put them in `~/.config/rewind/keys.properties`, outside the repository; the build reads them from there.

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

## Building

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
