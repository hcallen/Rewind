# Rewind

Watch live streams and replays from **BitChute, Kick, Odysee, Rumble, Twitch, Vaughn Live and YouTube** on Android TV, Google TV or Fire TV. Resume where you left off or watch up to four streams at once.

[Download Rewind.apk](https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk) · [Install](#installing) · [Remote controls](#remote-controls) · [Twitch setup](#twitch-setup)

![Multi-view: all four services live at once — Rumble, Twitch, YouTube and Kick side by side](docs/screenshots/multiview-services.jpg)

| | |
|---|---|
| ![Watch together in Live now and the Relax follow group](docs/screenshots/home.jpg) | ![Options over two streams, in sections: Streams (add, change, full screen, remove), then This stream](docs/screenshots/multiview-options.jpg) |
| **Home:** Continue watching, Live now, follow groups and line-ups from every service | **Multi-view options (`Hold OK` / `Menu`):** grouped into Streams, This stream and All streams |
| ![Multi-view grid: four live streams at once](docs/screenshots/multiview.jpg) | ![Multi-view focus layout: one large stream with three beside it](docs/screenshots/multiview-focus.jpg) |
| **Multi-view:** up to four streams at once; steer the sound with `◀ ▲ ▼ ▶` | **Focus layout:** one large stream with the rest beside it |
| ![Adding a stream right over a full-screen live stream: followed live channels first, search and service filters](docs/screenshots/add-stream.jpg) | ![Live stream options: add stream, change stream, watch from the start, past streams, quality and chat](docs/screenshots/live-options.jpg) |
| **Add stream:** followed live channels first, or search any streamer | **Live options:** add or change a stream, watch from the start, past streams, quality and chat |
| ![Search: chess channels from BitChute, Kick, Odysee, Rumble, Twitch, Vaughn and YouTube in one list](docs/screenshots/search.jpg) | ![A channel page: live now, follow, groups and hide, and past streams](docs/screenshots/channel.jpg) |
| **Search:** channels from every service in one list | **Channel page:** live now, follow, groups and past streams |
| ![Live streams settings with When a live stream ends selected](docs/screenshots/live-streams.jpg) | ![The phone & computer page: send links, Watch later, a remote D-pad and the sleep timer, with the TV's settings sections in the menu](docs/screenshots/web.jpg) |
| **Live streams** lets you choose what happens when a stream ends. | **Companion page:** send links, Watch later, a remote and the sleep timer |
| ![Chat settings with history and per-service controls for Kick chat stats](docs/screenshots/settings.jpg) | ![Your stats: watch time, sessions, streaks and the last two weeks by service](docs/screenshots/stats.jpg) |
| **Settings:** sections on the left, choices on the right | **Stats:** watch time, streaks, the last two weeks, data used and services |

## Features

### Home screen
- Reorder, hide and filter rows by service. Show follow groups and saved line-ups on Home.
- See cached live channels immediately. Choose how often **Live now** refreshes and get alerts when channels go live.
- Search all seven services by channel, category or language. Hold **OK** on a tile to hide a channel.

### Live streams
- Join live, rewind or watch from the start on Kick, Rumble, Twitch and YouTube. Catch up at **1.25×–2×**.
- Switch channels with **CH+ / CH−**, change quality, listen in audio-only mode or enable YouTube captions.
- When a stream ends, follow a Twitch raid while signed in, switch to the most-watched channel among your live follows, choose a channel or stay put.

### Chat and stats
- Show chat beside the video or as a transparent overlay. Chat supports badges and emotes from 7TV, BetterTTV and FrankerFaceZ. Scan the QR code to chat from your phone.
- Filter bots, commands and emote-only messages. In **Settings ▶︎ Chat ▶︎ Hidden chatters**, enter names separated by commas for one service or all services.
- Hold **OK** and open **Chat ▶︎ Chat stats** to choose the panel corner, history length and metrics for the current service. Track chatters, message rates, top chatter, emotes and moderator actions.
- Track Twitch subs, bits and raids, YouTube memberships, Rumble rants and Odysee tips. YouTube Super Chat and Super Sticker totals show purchases by currency before deductions.
- Resume stats across sessions. Review the last 5–50 streams in **History & storage** or download the full breakdown as JSON from the companion page.

### Past streams
- Resume playback, preview seeks, save bookmarks and queue streams in **Watch later**. Adjust speed from **1× to 2×** or set a sleep timer.
- Replay chat in sync on Kick, Twitch and YouTube. Jump to Kick’s busiest chat moments with the **Hype map**.

### Multi-view
- Mix up to four live streams and replays in **Grid** or **Focus**. Select a stream for audio and chat. Each stream has its own playback controls.
- Use **Watch together** in **Live now** or a follow group. Save line-ups and switch between them with **CH+ / CH−**.

### Stream health and performance
- Open **Menu ▶︎ Stream health** for resolution, frame rate, bitrate, buffering, dropped frames and live delay.
- In **Settings ▶︎ Watching**, preload channels, retry frozen streams or enable low memory mode.
- Check startup and Twitch playback times in **About & updates ▶︎ Startup diagnostics**.

### Companion page
Open **Phone & computer** from the side menu. Scan the QR code or visit `http://<tv-ip>:13390/rewind` on the same network.

Control playback, send links, [import follows](#following-channels), change settings, back up Rewind or copy your setup to another TV.

### Preferences and storage
- View watch time, streaks, top channels and data usage by service.
- Manage history and cache size in **History & storage**. Read local crash reports under **About** on the companion page.
- Choose from 13 languages and enable the services you use.

## Installing

[Download the latest APK](https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk) or enter **8683997** in Downloader ([short link](https://aftv.news/8683997)). Update later in **Settings ▶︎ About & updates**.

### A. Downloader app (easiest)

**Google TV / Android TV**
1. Settings ▶︎ System ▶︎ About ▶︎ click **Android TV OS build** 7 times to turn on Developer options.
2. Install **Downloader** (by AFTVnews) from the Play Store.
3. Settings ▶︎ Apps ▶︎ Security & restrictions ▶︎ **Unknown sources** ▶︎ allow **Downloader**.
4. Open Downloader, enter **8683997**, and choose **Install**.

**Amazon Fire TV / Fire Stick**
1. Install **Downloader** (by AFTVnews) from the Amazon Appstore.
2. Settings ▶︎ My Fire TV ▶︎ **Developer options** ▶︎ **Install unknown apps** ▶︎ turn on **Downloader**. If Developer options is missing: Settings ▶︎ My Fire TV ▶︎ **About** ▶︎ click your device's name 7 times.
3. Open Downloader, enter **8683997**, and choose **Install**.

### B. From a computer with ADB

**TV on Ethernet (or Wi-Fi):**
1. On the TV, turn on ADB (enable Developer options first using the steps above):
   - Google TV: Settings ▶︎ System ▶︎ Developer options ▶︎ **USB debugging**. This also enables ADB over the network.
   - Fire TV: Settings ▶︎ My Fire TV ▶︎ Developer options ▶︎ **ADB debugging**.
2. Find the TV's IP address: Settings ▶︎ Network & Internet (Google TV) or Settings ▶︎ My Fire TV ▶︎ About ▶︎ Network (Fire TV).
3. On the computer: `adb connect <tv-ip>:5555`, then accept the **Allow USB debugging?** prompt on the TV.
4. `adb install -r Rewind.apk`

**TV on Wi-Fi, using wireless debugging:**
1. On the TV: Developer options ▶︎ **Wireless debugging** ▶︎ **Pair device with pairing code**.
2. `adb pair <tv-ip>:<pair-port>` (enter the code), then `adb connect <tv-ip>:<port>`.
3. `adb install -r Rewind.apk`

### C. From a phone

Send `Rewind.apk` with **Send Files to TV** (installed on both phone and TV), then open it on the TV.

### Updates

Updates keep your follows, watch positions, settings and keys. To reopen Rewind automatically after updates, allow *Display over other apps* with `adb shell appops set app.rewind SYSTEM_ALERT_WINDOW allow`.

## Remote controls

Hold **OK** or press **Menu** for options. Press **Back** to close a menu.

| Where | Button | Action |
|---|---|---|
| Home | ◀ at the left edge | Open the side menu |
| Home | Back | Close the side menu or exit Rewind |
| Lists | OK / Hold OK | Open an item / see channel or playback options |
| Playback | OK / Play-Pause | Pause or resume |
| Playback | ▲ ▼ | Show stream info or progress |
| Live | ◀ | Rewind. Press OK to play or Back to return live |
| Live | CH+ / CH− | Switch between live follows |
| Replay | ◀ ▶︎ | Seek 10, 15 or 30 seconds. Hold for larger steps |
| Replay | Rewind / Fast-forward | Seek one minute |
| Multi-view | Arrow keys | Select a stream. With progress visible, ◀ ▶︎ seek |
| Multi-view | OK / Mute | Pause the selected stream / mute all streams |
| Multi-view | CH+ / CH− | Switch saved line-ups |
| Multi-view | Back | Keep the selected stream full screen or return from a line-up |

## Following channels

In **Settings ▶︎ Add channels**, enter comma-separated names and choose **Add**. Use `@handles` for YouTube and Odysee, or the channel ID from the URL for BitChute.

To import a list, open **Add channels** on the [companion page](#companion-page). Paste names or links, or import a file.

- **Kick**: on [kick.com/following](https://kick.com/following), choose **Channels**, scroll until every channel has loaded, and save the page (`Ctrl+S`).
- **Rumble**: save [rumble.com/account/subscriptions](https://rumble.com/account/subscriptions) (`Ctrl+S`).
- **YouTube**: at [takeout.google.com](https://takeout.google.com/takeout/custom/youtube), choose *All YouTube data included*, keep only **subscriptions**, export, and use `subscriptions.csv`. A NewPipe, LibreTube or FreeTube export works too.
- **Twitch** — After [setup](#twitch-setup), select **Twitch ▶︎ Import my Twitch follows** or upload your saved [following page](https://www.twitch.tv/directory/following/channels).

## Twitch setup

Use a free **Client ID** for Twitch. The other six services work without setup.

**Get a Client ID on a computer**

1. Your Twitch account needs a verified email and [two-factor authentication](https://www.twitch.tv/settings/security) turned on.
2. Sign in at [dev.twitch.tv/console](https://dev.twitch.tv/console). If you've only just turned on two-factor authentication, refresh the page.
3. Choose **Applications ▶︎ Register Your Application** and fill in:
   - **Name**: anything no one else has used, such as `<your-username>-rewind`
   - **OAuth Redirect URLs**: `http://localhost`, then **Add**
   - **Category**: Application Integration
   - **Client Type**: Public
4. Tick **I'm not a robot** and choose **Create**.
5. Choose **Manage** next to your app and copy the **Client ID**.

**Add it to Rewind**

1. On the TV, choose **Phone & computer** in the side menu and keep Rewind open.
2. On the computer, open the address shown under the QR code.
3. Go to **Twitch**, paste the Client ID and choose **Save**.

**Sign in**

1. Choose **Sign in with Twitch** on the same page, or **Settings ▶︎ Twitch ▶︎ Sign in to Twitch** on the TV. You get a short code.
2. Open [twitch.tv/activate](https://www.twitch.tv/activate) with the page's button or the TV's QR code, check the code and choose **Authorize**.

Rewind renews your sign-in automatically. Use the same Client ID across TVs and sign in on each. Manage it in **Settings ▶︎ Twitch**.

For Turbo or subscription benefits, also choose **Sign in to Twitch player**.

## Building

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

For a private build, set `TWITCH_CLIENT_ID` in `~/.config/rewind/keys.properties`. The APK includes this value.

## Privacy

Rewind stores follows, history, stats, settings and keys on your TV. The companion page runs on your local network. Rewind adds no ads, analytics or telemetry.

Rewind connects directly to streaming services, emote providers (7TV, BetterTTV and FrankerFaceZ) and GitHub for updates. Streaming services see your IP address and viewing activity and may show ads.

## License

[PolyForm Noncommercial License 1.0.0](LICENSE.md). Streams, channel names and images belong to their respective owners.
