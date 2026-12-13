# Rewind

A lightweight app for Android TV, Google TV and Fire TV that puts **BitChute, Kick, Odysee, Rumble, Twitch, Vaughn Live and YouTube** together in one place, made for the remote. It remembers where you stopped in every past stream, can start a live stream from its beginning, and plays up to four streams at once. Nothing is tracked, everything stays on your TV, and the app is about 1 MB.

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
- **Stream tiles** show the title on the first line and the channel and viewing details underneath. Service badges, live status, duration and progress appear on the thumbnail.
- **All seven services in one place**: Continue watching, Watch later, Live now, Past streams, Following, your follow groups, Recently watched and saved line-ups.
- **Your layout**: reorder or hide rows, filter each by service, and set how many streams each shows. Streams from the last 24 hours are marked **NEW**.
- **Side menu**: press ◀ at the left edge for search, stats, settings and a jump to any row.
- **Hide a channel** from any home or Search & browse tile: hold **OK** and choose **Hide channel**. Show it again in **Settings → Watching**.
- **Always up to date**: Live now checks who's live every 5 minutes while it's on screen (choose 30 seconds to 10 minutes in **Settings → Home screen**).
- **Opens straight away**: Rewind shows who was live at its last check right away and updates each service as it answers. The cursor stays on the first tile until you move it, and later refreshes keep the tile you're on where it is.
- **Who's live, at a glance**: a small note in the top right says how long ago Rewind last checked who's live, and a pop-up at the bottom shows while it checks (can be turned off in **Settings → Home screen**).

### Live streams
- **When a live stream ends**, Rewind can follow a Twitch raid while you’re signed in or switch to the live channel you follow with the most viewers. The 10-second countdown gives you time to pick another channel or stay put. In **Settings → Live streams**, you can also choose **Show the choices** or **Do nothing**.
- **Watch from the start**: join live, resume where you left off, or start from the beginning (Kick, Rumble, Twitch and YouTube).
- **Pause, rewind and catch up**: go back with ◀ (up to 12 hours on YouTube), then catch up to live at `1.25×`–`2×`.
- **Live chat**: beside the video or over it with a fully transparent background and shadowed text, with emotes (including 7TV, BetterTTV and FrankerFaceZ) and badges on Kick, Twitch and Rumble.
- **Chat filters**: hide bots, `!commands`, emote-only messages or chosen chatters. In **Settings → Chat → Hidden chatters**, save comma-separated names under **All services** or just the service you choose. Scan a QR code to chat from your phone.
- **See what moderators removed** (Twitch): deleted messages stay in chat, dimmed and labelled **Deleted by a moderator**, **Timed out** or **Banned**. Prefer them gone? Turn off **Show messages moderators remove** in **Settings → Chat** or the stream's chat options.
- **Chat stats**: counted in the background while chat runs and shown in a panel over the video, in the same style as stream health. It says how long they've been counted, then chatters (and what share of the viewers that is), messages, messages a minute now and at the peak, the top chatter and their share of messages, and the top emote's picture with how many times it was used. Each chat adds what it can tell: Twitch has bans, timeouts, deleted messages, sub tiers (Prime, Tier 1–3, gifted) and support (subs, gifted subs, bits and raids); YouTube has Super Chats, Super Stickers, memberships and gifted memberships; Rumble has rants and their total; Odysee has tips. Twitch, Kick, YouTube and Rumble show how many chatters are subscribers, members, moderators, VIPs, followers and more. Kick, YouTube, Rumble, Odysee and Vaughn use a compact overlay. Hold OK during playback and open **Options → Chat → Chat stats** to set collection, panel visibility, corner and history length. Under **Stats to display**, toggle metrics for the current stream’s service. In multi-view, open the options for the stream you want. You can also pick a service in **Settings → Chat → Stats to display**. Saved stats keep the full breakdown. Support counts as a chat message only when it comes with a message of its own. On past streams the replay is counted as it plays (Kick, Twitch and YouTube), next to the stream's views; on Kick the whole stream's chat is also estimated up front. Hidden message types (emote-only, bots, hidden chatters) still count.
- **YouTube paid chat**: see Super Chat and Super Sticker amounts grouped by the currency shown in chat. **Paid chat total** sums displayed purchases before deductions. Memberships and gifted memberships have their own counts.
- **Chat stats history**: while chat is active, Rewind saves new chat stats about once a minute, even with the panel hidden, and again when you leave the stream, with the streamer, service, title, date and length (keep the last 5 to 50, in **Settings → Chat → Chat stats**). If you stop watching and come back to the same stream (or the same past stream), the stats pick up where they left off and the panel says how many viewing sessions they add up; parts of a replay you watch again aren't counted twice. Look back at them in **Settings → History & storage**, or on the phone & computer page's History, where **Download JSON** saves them all as one file: every count as its own field, grouped by broadcast with a combined total, and each viewing session's times, chatters, emotes and messages per minute so you can add them up your own way.
- **Fast switching**: **CH+ / CH-** steps through your live follows, and **Change stream** searches everything. Rewind keeps a recently used Twitch player ready for quick channel changes. Reopening the same live channel resumes the player directly. If a switch stalls, Rewind automatically loads a fresh player.
- **Quality, captions (YouTube) and audio only**, which saves data.

### Past streams
- **Pick up where you left off** in every stream, even one you started while it was live.
- **Seek previews**: a small picture above the bar shows where you'll land (Kick, Rumble, Twitch and YouTube).
- **Chat replay** in step with the video (Kick, Twitch and YouTube).
- **Hype map and hype moments** (Kick): the seek bar shows where chat got busiest, and **Hype moments** in the options lists those spots, busiest first, so you can jump straight there; each starts just before the hype began.
- **Bookmarks, Watch later, `1×`–`2×` speed, Up next and a sleep timer.**

### Multi-view
- **Watch together** opens the first two to four live channels in a row, using its current service filter and live sort order. One switch in **Settings → Home screen** controls the card in both **Live now** and follow groups.
- **Up to four streams at once**, live or past, from any mix of services. Show them in a **Grid**, or one large in **Focus**.
- **Chat column**: the streams on one side and the picked stream's chat on the other, so chat never covers a stream.
- **Each stream keeps its own** seek bar, chat, speed and quality. Only the picked one plays sound.
- **Rewind & fast-forward** one stream from its options: `◀ ▶` move through it, **OK** when done. Live streams that are behind get **Jump to live**.
- **Twitch past streams** show their chat replay here too, in the chat column or over the stream.
- **Saved line-ups** open from Home or with **CH+ / CH-**.

### Following & search
- **Follow groups**: each group gets its own row on the home screen.
- **Import follows** from YouTube (Google Takeout, NewPipe, LibreTube, FreeTube), Kick, Rumble or your Twitch account.
- **Search and browse** every service at once, by category or language.
- **Go-live pop-ups**: press **OK** to switch to the channel, or hold **OK** to watch it beside your stream.

### Stream health and performance
- **Hold OK** or press **Menu** during playback and choose **Stream health** to show it and pick its corner, or use **Settings → Watching → Stream health**. Your choice stays on as you change streams, including in multi-view. It shows playback status and time spent buffering since it opened, plus the measurements the player reports, such as resolution, frame rate, bitrate, codec, dropped frames, buffered seconds and live delay. With chat stats in the same corner, the two stack at the same width; both move aside to keep clear of the chat and the seek bar.
- **Settings → Watching** includes **Low memory mode** for smaller pictures, a smaller image cache and shorter built-in player buffers. Rewind also adapts thumbnails to fast scrolling and memory pressure.
- **Preload channels** keeps live channel details ready for switching. **Recover frozen streams** retries stalled playback up to three times. Both switches are in **Watching** on the TV and phone.
- **History & storage** on the TV and **History** on the phone include a **Storage dashboard** for cached pictures, web pages, history, settings and free space.
- **About & updates → Startup diagnostics** shows app setup, first layout, live check duration, each service’s check time, time until the remote is ready, and how long Twitch took to report playback with a fresh or reused player. These timings are available on the TV and phone page.

### Phone & computer page
Choose **Phone & computer** in the side menu and scan the QR code, or open `http://<tv-ip>:13390/rewind` on the same network.
- **Remote control**: send links, type on the TV, and control playback.
- **Manage** follows, groups, settings, Twitch sign-in and API keys. Settings use the same sections, order and names as on the TV.
- **Stats**: the same charts as on the TV, data used included.
- **Copy everything to another TV**, or save and restore a backup.

### And also
- **13 languages**, and you can turn each service on or off.
- **Watch stats**: watch time, streaks, top channels and data used per day and per service, kept on your TV.
- **History controls**: clear any list separately, or clear the cache to free up space, on the TV or in the **History & storage** tab of the phone & computer page.
- **Cache size limit**: 500 MB by default (less on a TV that's short on space), or choose 100 MB to 1 GB in **Settings → History & storage**; when it's full, the oldest saved files go first.
- **Crash reports**: if Rewind ever crashes, the report is kept on the TV (the newest 10) and can be read in **About** on the phone & computer page.
- **In-app updates** that keep your follows, settings and keys.

## Installing

One APK works on Google TV, Android TV and Amazon Fire TV. The latest version is always at this link (<a href="https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk" target="_blank" rel="noopener noreferrer">Rewind.apk</a>):

```
https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk
```

Shorter, for typing with a remote: <a href="https://aftv.news/8683997" target="_blank" rel="noopener noreferrer">aftv.news/8683997</a>, or the code **8683997** in the **Downloader** app.

After that, Rewind updates itself from **Settings → About & updates**.

### A. Downloader app (easiest)

**Google TV / Android TV**
1. Settings → System → About → click **Android TV OS build** 7 times to turn on Developer options.
2. Install **Downloader** (by AFTVnews) from the Play Store.
3. Settings → Apps → Security & restrictions → **Unknown sources** → allow **Downloader**.
4. Open Downloader, enter **8683997**, and choose **Install**.

**Amazon Fire TV / Fire Stick**
1. Install **Downloader** (by AFTVnews) from the Amazon Appstore.
2. Settings → My Fire TV → **Developer options** → **Install unknown apps** → turn on **Downloader**. If Developer options is missing: Settings → My Fire TV → **About** → click your device's name 7 times.
3. Open Downloader, enter **8683997**, and choose **Install**.

### B. From a computer with ADB

**TV on Ethernet (or Wi-Fi):**
1. On the TV, turn on ADB (enable Developer options first using the steps above):
   - Google TV: Settings → System → Developer options → **USB debugging**. This also enables ADB over the network.
   - Fire TV: Settings → My Fire TV → Developer options → **ADB debugging**.
2. Find the TV's IP address: Settings → Network & Internet (Google TV) or Settings → My Fire TV → About → Network (Fire TV).
3. On the computer: `adb connect <tv-ip>:5555`, then accept the **Allow USB debugging?** prompt on the TV.
4. `adb install -r Rewind.apk`

**TV on Wi-Fi, using wireless debugging:**
1. On the TV: Developer options → **Wireless debugging** → **Pair device with pairing code**.
2. `adb pair <tv-ip>:<pair-port>` (enter the code), then `adb connect <tv-ip>:<port>`.
3. `adb install -r Rewind.apk`

### C. From a phone
Send `Rewind.apk` with **Send Files to TV** (installed on both phone and TV), then open it on the TV.

Rewind appears in the TV's app row (on Fire TV, under **Your Apps & Games**). Updates keep your follows, watch positions, settings and keys. To have Rewind reopen by itself after an update, allow *Display over other apps* once: `adb shell appops set app.rewind SYSTEM_ALERT_WINDOW allow`.

## Remote controls

| Where | Button | Does |
|---|---|---|
| Lists | OK | Open |
| Home screen | Back | Leave Rewind (with the side menu open: close the menu) |
| Any card | Menu | Same as holding OK |
| Live card | Hold OK | Open the channel page |
| Followed channel card | Hold OK | Options: watch live, multi-view, open channel, groups, unfollow |
| Recently watched card | Hold OK | Options: watch live, open channel, follow, remove, clear history |
| Recent search chip | Hold OK | Options: search again, remove, clear recent searches |
| Past stream card | Hold OK | Options: watch live (if still live), play from the beginning, resume, add/remove Watch later, mark as watched, forget position, open channel |
| Past stream | OK / Play-Pause | Pause or play |
| Past stream | ◀ ▶ | Seek by your chosen step (10/15/30 s; hold for bigger steps up to 2 min) |
| Past stream | Rewind / Fast-forward | Seek 1 min |
| Past stream | ▲ ▼ | Show progress (with gold bookmark ticks) |
| Past stream | Hold OK / Menu | Options: add or change stream, jump to live (if still live), start from the beginning, speed, catch up to live, quality, chat, sleep timer, bookmarks, hype moments (Kick), audio only, stream health, captions (YouTube), mark watched, open the channel, open on your phone |
| Live stream | ◀ | Rewind (Kick, Rumble, Twitch & YouTube). Hold for bigger steps, OK plays from there, Back returns to live |
| Live stream | OK / Play-Pause | Pause or play. It resumes where you paused; **Jump to live** in the options goes back to now |
| Live stream | ▲ ▼ ▶ | Info bar (channel, title, viewers) |
| Live stream | Hold OK / Menu | Options: add or change stream, jump to live (when behind), watch from the start, past streams, quality, chat (position, size, filters, chat stats, chat from your phone), audio only, stream health, sleep timer, follow, open on your phone. Each service shows the options it supports |
| Live stream | CH+ / CH- | Zap to the next / previous live stream |
| Multi-view | ◀ ▲ ▼ ▶ | Pick a stream; it gets the sound and chat. The first press shows which one is picked. While its progress bar shows, ◀ ▶ seek |
| Multi-view | OK | Pause or play the picked stream |
| Multi-view | Mute | Mute or unmute all streams |
| Multi-view | CH+ / CH- | Cycle through saved line-ups |
| Multi-view | Hold OK / Menu | **Streams**: add, change, put in main view, watch full screen, remove. **This stream**: jump to live, rewind & fast-forward, and the picked stream's options. **All streams**: layout (grid or focus, with or without a chat column), quality, mute all, sleep timer, line-ups |
| Multi-view | Back | Keep watching the picked stream full screen. If you opened a line-up or **Watch live together**, go back to where you came from |
| Options panel | ▲ ▼, OK | Move, choose; ◀ or Back closes |

## Following channels

BitChute, Kick, Odysee, Rumble, Vaughn Live and YouTube work right away, with no account or key. Twitch needs a [one-time setup](#twitch-setup) first.

**By name**: in **Settings → Add channels**, type names separated by commas and choose **Add** (`@channelhandle` for YouTube and Odysee; the name in the channel's link for BitChute, like `omegon` from bitchute.com/channel/omegon). The phone & computer page has the same boxes and is easier to type on.

**From a list**: choose **Phone & computer** in the side menu, open the address it shows on a computer on the same network, and go to **Add channels**. Paste channel links or names, or choose a file:

- **Kick**: on <a href="https://kick.com/following" target="_blank" rel="noopener noreferrer">kick.com/following</a>, choose **Channels**, scroll until every channel has loaded, and save the page (`Ctrl+S`).
- **Rumble**: save <a href="https://rumble.com/account/subscriptions" target="_blank" rel="noopener noreferrer">rumble.com/account/subscriptions</a> (`Ctrl+S`).
- **YouTube**: at <a href="https://takeout.google.com/takeout/custom/youtube" target="_blank" rel="noopener noreferrer">takeout.google.com</a>, choose *All YouTube data included*, keep only **subscriptions**, export, and use `subscriptions.csv`. A NewPipe, LibreTube or FreeTube export works too.
- **Twitch** (after the setup below): no file needed, choose **Import my Twitch follows** on the **Twitch** tab. A saved <a href="https://www.twitch.tv/directory/following/channels" target="_blank" rel="noopener noreferrer">twitch.tv/directory/following/channels</a> page or a list of usernames works too.

## Twitch setup

Twitch is the only service that needs a key: a free **Client ID** from your own Twitch account (no client secret). It takes about 5 minutes.

**1. Get a Client ID** (on a computer)

1. Your Twitch account needs a verified email and <a href="https://www.twitch.tv/settings/security" target="_blank" rel="noopener noreferrer">two-factor authentication</a> turned on.
2. Sign in at <a href="https://dev.twitch.tv/console" target="_blank" rel="noopener noreferrer">dev.twitch.tv/console</a>. If you've only just turned on two-factor authentication, refresh the page.
3. Choose **Applications → Register Your Application** and fill in:
   - **Name**: anything no one else has used, such as `<your-username>-rewind`
   - **OAuth Redirect URLs**: `http://localhost`, then **Add**
   - **Category**: Application Integration
   - **Client Type**: Public
4. Tick **I'm not a robot** and choose **Create**.
5. Choose **Manage** next to your app and copy the **Client ID**.

**2. Add it to Rewind**

1. On the TV, choose **Phone & computer** in the side menu and keep Rewind open.
2. On the computer, open the address shown under the QR code, such as `http://192.168.1.50:13390/rewind`.
3. Go to **Twitch**, paste the Client ID and choose **Save**.

**3. Sign in**

1. Choose **Sign in with Twitch** on the same page, or **Settings → Twitch → Sign in to Twitch** on the TV. You get a short code.
2. Open <a href="https://www.twitch.tv/activate" target="_blank" rel="noopener noreferrer">twitch.tv/activate</a> with the page's button or the TV's QR code, check the code and choose **Authorize**.

Rewind shows you're signed in within a few seconds. It renews the sign-in by itself, but Twitch may ask you to sign in again if you don't use Rewind for 30 days.

**Good to know**

- The Client ID and sign-in stay on your TV and are kept when Rewind updates.
- To change or remove the Client ID, go to **Settings → Twitch** on the TV, or the **Twitch** tab on the phone & computer page.
- With more than one TV, you can use the same Client ID on each, but sign in on each one.
- **Ad-free with Turbo or channel subs** (optional): also choose **Settings → Twitch → Sign in to Twitch player**. You can type your password from the page's **Home & remote** tab.

## Building

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

To build your Twitch Client ID into the app, so people using that APK only have to sign in, put it in `~/.config/rewind/keys.properties` first:

```properties
TWITCH_CLIENT_ID=...
```

## Privacy

Rewind doesn't track you or send your information anywhere. There are no ads, analytics, telemetry or Rewind servers.

- **Everything stays on your TV**: follows, groups, watch history, positions, Watch later, bookmarks, stats, settings and keys.
- **Local companion page**: the phone & computer page (`http://<tv-ip>:13390/rewind`) runs on your TV and is only reachable on your home network.
- **Direct connections only**: to the seven services for streams and channels, to 7TV, BetterTTV and FrankerFaceZ for emotes, and to GitHub for updates.
- **Ads come from the services**: Rewind adds none. Ad breaks in Twitch or YouTube streams come from those services.
- **The services keep their own records**: as with any app, they see your IP address and what you watch, under their own privacy policies. Rewind sends them only what's needed to load what you ask for.

## License

Rewind is released under the [PolyForm Noncommercial License 1.0.0](LICENSE.md). You're free to use, study, change and share it for any noncommercial purpose; selling it or using it commercially isn't permitted. Streams, channel names and pictures belong to their creators and to BitChute, Kick, Odysee, Rumble, Twitch, Vaughn Live and YouTube.
