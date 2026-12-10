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
| ![Rewinding a live stream with the left button: 1:41 behind live](docs/screenshots/live-rewind.jpg) | ![Your stats: watch time today, this week, this month, all time, streak, last two weeks and services](docs/screenshots/stats.jpg) |
| ![Settings: home screen rows in your order and adding channels by name](docs/screenshots/settings.jpg) | |

## Features

- **One home screen for every service**: Continue watching, Watch later, Live now (followed channels currently live), Past streams (recent past streams from channels you follow), Following, your follow groups, Recently watched streamers and saved multi-view line-ups mix Kick, Twitch, YouTube and Rumble, with each card marked by its service.
- **Continue watching & Watch later**: every past stream you start is saved with your position, and you can hold OK on any past stream to add it to your **Watch later** queue on the home screen (items automatically clear once finished).
- **Resume or start over**: opening a past stream you've watched before offers to resume or start from the beginning.
- **Join streams where they are now**: opening a stream that's still live takes you to its newest point; **Start from the beginning** (hold OK) goes back to its start, and if you'd watched some of it before you can pick the live point, your place, or the beginning.
- **Rewind a live stream**: press **◀** while watching live to move back through everything streamed so far (hold to go faster); it plays from there after a moment or when you press OK, and **▶** to the end or Back returns to live.
- **Watch a live stream from the start**: when a channel is live, choose **From the start** on its page or in the live player. Your place is saved the same way, and skipping ahead goes right up to the newest part of the stream. When the stream ends, Continue watching keeps your place.
- **Speed, catch-up, bookmarks, dim screen, stream info, sleep timer & autoplay next**: adjust playback speed (1×–2× on Kick, YouTube and Rumble), turn on **Catch up to live** (1.5× until you reach live, then back to normal), save timestamp **Bookmarks** (shown as gold ticks on the seek bar so you can jump back to favourite moments), **Dim screen** for OLED-safe audio-only listening (any key wakes), toggle a **Stream info** overlay on Kick live streams and Rumble (resolution, fps, bitrate, codec, buffer & live delay), set a **Sleep timer** (15–90 minutes), and automatically queue the channel's next past stream when one ends.
- **Open on your phone**: from the options while watching, show a QR code that opens the same stream on your phone, at the moment you're at.
- **Channel zapping**: while watching a live stream full screen, press **CH+ / CH-** or choose **Switch channel** to surf live streams without returning to the home screen.
- **Multi-view**: watch up to four live streams at once, from any mix of services, in **Grid** or **Focus** layout (one large main stream with the rest stacked beside it). Add streams instantly right over a full-screen live stream without interrupting it, pick from Following, Live now, or a search across every service, **mute all streams** in one tap, and **save line-ups** to reopen them together from the home screen, inside multi-view, or by pressing **CH+ / CH-**. The highlighted stream has the sound, quality adjusts automatically to how many streams are on (best with one, 720p with two, 540p with three or four), and you can choose a quality for all streams or for a single one.
- **Live chat, chat replay & heatmap**: show live chat beside live streams, and chat replay beside past Kick and YouTube streams in step with playback (also after seeking). Past Kick streams show a **chat activity heatmap** along the seek bar so you can jump straight to busy moments. Show or hide chat, put Kick chat replay over the video with a clear background, and hide messages that are only emotes or emoji.
- **Following, past streams, follow groups & go-live alerts**: channels you follow appear in **Live now** when streaming and their recent past streams appear in **Past streams** right on the home screen (newest first, with progress bars and time left). Follow channels from search or their page, or **add a whole list at once**: type names separated by commas for each service in Settings or from your phone or computer, paste channel links, or import your YouTube subscriptions from Google Takeout (or a NewPipe, LibreTube or FreeTube export), Kick's followed list, or a saved Rumble subscriptions page. Names and pictures fill in automatically. Organise followed channels into custom **groups** that each appear as their own row on the home screen, and turn on optional go-live pop-up alerts in Settings.
- **Categories & Search**: browse live streams by category or any custom game/topic across every service at once, or search channels by name across all services or filtered to a single service — with **Recent searches** saved for quick repeat lookups.
- **Recently watched**: Rewind keeps track of the last streamers you watched (live, past streams or multi-view) in a **Recently watched** row on the home screen, even if you haven't followed them yet.
- **Phone & computer helper**: open **Phone** and scan the QR code — or open `http://<tv-ip>:13390/rewind` in any browser on your computer or phone (same network) — to type into any box on the TV, send a Kick/Twitch/YouTube/Rumble link to open on the TV, search, add channels by name for each service, import follow lists and files, paste in API keys on the TV, or download and restore a backup of your follows, groups, positions, settings and saved line-ups.
- **Choose your services**: Settings → Services picks whose streams appear in Continue watching, Live now, Past streams, Following, Recently watched, Categories, search and multi-view.
- **Arrange the home screen**: Settings → Home screen rows puts the rows in the order you like and hides the ones you don't use. Past streams you haven't opened yet from the last day are marked **NEW**, and Live now can be ordered by most viewers, most recently started, or name.
- **Your stats**: **Stats** on the home screen shows your watch time today, over the last 7 and 30 days and in total, your streak of days in a row, the last two weeks as a chart, time by service, live vs past vs multi-view, your most watched channels and categories, and the hours you watch most. Channel pages show how long you've watched that channel, a short recap of your week appears on the first visit of a new week, and an optional daily reminder pops up once you've watched a set number of hours. Stats stay on your TV and go into your backup.
- **Make it yours**: choose what Rewind opens with (home, the last live channel you watched, or a saved multi-view line-up), the highest quality for single streams (handy on slower connections), the catch-up speed, the chat text size, and hide channels you never want suggested in Categories, live lists or channel zapping.
- **Channel pages**: watch live, watch from the start, follow, manage groups, hide the channel, see your watch time for it, and browse past streams with progress bars and time left.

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
| Past stream | Hold OK / Menu | Options: play/pause, jump to live (while the stream is still live), start from the beginning, speed, catch up to live, sleep timer, bookmark spot / jump to bookmarks, dim screen, stream info (Rumble), chat replay, open on your phone, mark watched, add stream, open the channel |
| Live stream | ◀ | Rewind through the stream (hold for bigger steps, OK plays from there, Back returns to live) |
| Live stream | OK / ▲ ▼ ▶ | Channel bar: + Add stream, From the start, Past streams |
| Live stream | Hold OK / Menu | Options: add a stream (instantly over the video), switch channel, watch from the start, past streams, live chat, dim screen, stream info (Kick & Rumble), sleep timer, open on your phone, follow |
| Live stream | CH+ / CH- | Zap to the next / previous live stream |
| Multi-view | ◀ ▲ ▼ ▶ | Pick a stream (it gets the sound) |
| Multi-view | OK | Change the picked stream |
| Multi-view | Mute | Mute or unmute all streams |
| Multi-view | CH+ / CH- | Cycle through saved line-ups |
| Multi-view | Hold OK / Menu | Options: put in main view, change/add/remove stream, grid or focus layout, save/load line-ups, quality, mute all, sleep timer, full screen, from the start, follow |
| Multi-view | Back | Carry on with the picked stream full screen |
| Options panel | ▲ ▼, OK | Move, choose; ◀ or Back closes |

## Following channels & API keys

Kick, YouTube and Rumble work right away, with no account and no setup; Twitch takes a one-time setup (below). Bring in the channels you follow by name or from a list, with no accounts involved.

- **Add channels by name**: in **Settings → Add channels by name**, type names separated by commas in the box for each service (for example `xqc, adinross` for Kick, `@mkbhd, @veritasium` for YouTube, `GrahamAllen, RussellBrand` for Rumble) and choose **Add**. The same boxes are on the phone & computer page, which is easier to type on.
- **Import from a computer or phone**: open `http://<tv-ip>:13390/rewind` in a browser on the same network while Rewind is open on the TV (the address is under **Phone** on the home screen) and scroll to **Import followed channels**:
  - **YouTube**: at <a href="https://takeout.google.com/takeout/custom/youtube" target="_blank" rel="noopener noreferrer">takeout.google.com</a>, choose *All YouTube data included*, keep only **subscriptions**, export, and choose `subscriptions.csv` from the download. A NewPipe, LibreTube or FreeTube subscriptions export works too.
  - **Kick**: open <a href="https://kick.com/api/v2/channels/followed-page" target="_blank" rel="noopener noreferrer">kick.com/api/v2/channels/followed-page</a> in a tab where you're signed in to Kick, copy all (`Ctrl+A`, `Ctrl+C`), and paste it into the import box.
  - **Rumble**: open <a href="https://rumble.com/account/subscriptions" target="_blank" rel="noopener noreferrer">rumble.com/account/subscriptions</a> while signed in to Rumble, save the page (`Ctrl+S`), and choose that `.html` file.
  - Or paste any list of Kick, Twitch, YouTube or Rumble channel links.
- **API keys**: enter them from a computer or phone, no rebuilding needed:
  1. On the TV, open **Phone** on the home screen (or **Settings → Your API keys → Enter keys from a computer or phone**). Note the address shown under the QR code, e.g. `192.168.1.50:13390/rewind`.
  2. On a computer or phone on the same network, open `http://192.168.1.50:13390/rewind` (keep Rewind open on the TV).
  3. Scroll to **Your API keys**, paste the keys, and click **Save keys**. They're stored only on your TV (and can optionally be included in a backup to copy to another TV).

  If you build the APK yourself, the Twitch client ID and YouTube API key can also go in `~/.config/rewind/keys.properties`, outside the repository, so they're compiled into the app (then nobody using that APK has to enter a client ID; they just sign in to Twitch):

```properties
TWITCH_CLIENT_ID=...
GOOGLE_API_KEY=...
```

### Twitch setup

Twitch works through its official API with your own client ID and a quick sign-in.

1. Open <a href="https://dev.twitch.tv/console" target="_blank" rel="noopener noreferrer">dev.twitch.tv/console</a> on your computer and sign in with your Twitch account (Twitch requires 2FA on your account before registering an app).
2. Click **Applications → Register Your Application**:
   - **Name**: pick a **globally unique name**, not just `Rewind` (Twitch requires unique app names; use something like `MyRewindTV` or `<your-username>-rewind`).
   - **OAuth Redirect URLs**: type `http://localhost` and click **Add**.
   - **Category**: select **Application Integration**.
   - **Client Type**: select **Public**.
   - Complete the verification and click **Create**.
3. Back under **Applications**, click **Manage** next to your app and copy the **Client ID**.
4. Open `http://<tv-ip>:13390/rewind` in your computer's browser while Rewind is open on the TV, paste the Client ID into **Twitch client ID** under **Your API keys**, and click **Save keys**.
5. On the TV, go to **Settings → Twitch → Sign in**, then visit <a href="https://www.twitch.tv/activate" target="_blank" rel="noopener noreferrer">twitch.tv/activate</a> (or scan the QR code on screen) and enter the code shown on the TV. Rewind stays signed in automatically.

No sign-in at all: register the app with **Client Type: Confidential** instead, click **New Secret**, and enter both the **Client ID** and the **Twitch client secret** under **Your API keys**. Rewind then uses an app token and the Twitch row in Settings shows **Ready**.

### YouTube API key (optional)

YouTube works without any key. To use the official YouTube Data API instead, in the <a href="https://console.cloud.google.com/" target="_blank" rel="noopener noreferrer">Google Cloud console</a> create a project, enable **YouTube Data API v3**, then *Credentials → Create credentials → API key*, and enter it as **YouTube API key** under **Your API keys**.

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
