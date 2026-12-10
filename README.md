# Rewind

A lightweight Android TV / Google TV / Fire TV app for watching **Kick, Twitch, YouTube and Rumble** with a remote, all mixed together. It remembers where you stopped in every past stream, lets you watch a stream that's still live from its beginning, and plays up to four live streams at once. Everything stays on your TV with zero tracking, and the whole app is under 1 MB.

![A past Kick stream with its chat replayed beside it, over the video](docs/screenshots/chat-replay.jpg)

| | |
|---|---|
| ![The home screen with the slim side menu: Live now, Following and your follow groups](docs/screenshots/home.jpg) | ![Multi-view focus layout playing live streams from Rumble, Kick and YouTube together](docs/screenshots/multiview-focus.jpg) |
| ![Adding a second stream directly over a full-screen live stream](docs/screenshots/add-stream.jpg) | ![Multi-view options: layout, saved line-ups, quality for all streams or just this one](docs/screenshots/multiview-options.jpg) |
| ![The side menu open: Home, Search & browse, Stats, Phone & computer, Settings, Refresh and Jump to a home row](docs/screenshots/side-menu.jpg) | ![Search & browse: search box, Following only, language, service chips, categories and live streams on Kick](docs/screenshots/search.jpg) |
| ![Past stream options with Kick chat activity heatmap on the seek bar, speed, and sleep timer](docs/screenshots/heatmap.jpg) | ![Live stream options: watch from the start, add a stream, past streams, live chat, sleep timer, follow](docs/screenshots/live-options.jpg) |
| ![A channel page: live now, follow & groups buttons, and past streams](docs/screenshots/channel.jpg) | ![Phone & computer helper: QR code and address to type, send links, search, enter your Twitch client ID, and back up Rewind](docs/screenshots/phone.jpg) |
| ![Rewinding a live stream with the left button: 1:41 behind live](docs/screenshots/live-rewind.jpg) | ![Your stats: watch time today, this week, this month, all time, streak, last two weeks and services](docs/screenshots/stats.jpg) |
| ![Settings: sections down the left, and Chat's position, size and replay settings on the right](docs/screenshots/settings.jpg) | ![The phone & computer page, laid out like Settings: send links or Watch later, remote D-pad, sleep timer, and following, Twitch, keys, stats and backup](docs/screenshots/web.jpg) |

## Features

- **One home screen for every service**: Continue watching, Watch later, Live now (followed channels currently live), Past streams (recent past streams from channels you follow), Following, your follow groups, Recently watched streamers and saved multi-view line-ups mix Kick, Twitch, YouTube and Rumble, with each card marked by its service.
- **Continue watching & Watch later**: every past stream you start is saved with your position, and you can hold OK on any past stream to add it to your **Watch later** queue on the home screen (or paste a video link from your phone or computer with **+ Watch later** without interrupting what you're watching). Items automatically clear once finished, and **Up next** offers both the channel's next stream and the next item in Watch later.
- **Resume or start over**: opening a past stream you've watched before offers to resume or start from the beginning.
- **Join streams where they are now**: opening a stream that's still live takes you to its newest point; **Start from the beginning** (hold OK) goes back to its start, and if you'd watched some of it before you can pick the live point, your place, or the beginning.
- **Rewind a live stream**: press **◀** while watching live to move back through everything streamed so far (hold to go faster); it plays from there after a moment or when you press OK, and **▶** to the end or Back returns to live.
- **Watch a live stream from the start**: when a channel is live, choose **From the start** on its page or in the live player. Your place is saved the same way, and skipping ahead goes right up to the newest part of the stream. When the stream ends, Continue watching keeps your place.
- **Speed, jump ahead, catch-up, bookmarks, dim screen, stream info, sleep timer & autoplay next**: adjust playback speed (1×–2× on Kick, YouTube and Rumble) and set a **Default playback speed** and **Seek step** (`10 s`, `15 s`, `30 s`) in Settings → Watching, use **Jump ahead / to time** (`+5 / +15 / +30 min`, `Halfway`, `Beginning`) to skip past intros, turn on **Catch up to live** (1.5× until you reach live, then back to normal), save timestamp **Bookmarks** (shown as gold ticks on the seek bar so you can jump back to favourite moments), **Dim screen** for OLED-safe audio-only listening (any key wakes), toggle a **Stream info** overlay on Kick live streams and Rumble (resolution, fps, bitrate, codec, buffer & live delay), set a **Sleep timer** (15–90 minutes or **End of video**), and automatically queue the channel's next past stream or your next **Watch later** item when one ends.
- **Chat on your phone**: turn on **Chat on your phone** in the options while watching live, and a small QR code sits in the corner of the stream; scan it to open the channel (in the Kick, Twitch or YouTube app if you have it) and join the chat while you watch on the TV. It stays on for every live stream until you turn it off.
- **Open on your phone**: from the options while watching, show a QR code that opens the same stream on your phone, at the moment you're at.
- **Channel zapping**: while watching a live stream full screen, press **CH+ / CH-** or choose **Switch channel** to surf live streams without returning to the home screen.
- **Multi-view**: watch up to four live streams at once, from any mix of services, in **Grid** or **Focus** layout (one large main stream with the rest stacked beside it). Add streams instantly right over a full-screen live stream without interrupting it, pick from Following, Live now, or a search across every service, **mute all streams** in one tap, and **save line-ups** to reopen them together from the home screen, inside multi-view, or by pressing **CH+ / CH-**. You can also turn on an optional **Watch together** card in Live now (Settings → Home screen) to launch up to 4 live followed channels in one click. The highlighted stream has the sound, quality adjusts automatically to how many streams are on (best with one, 720p with two, 540p with three or four), and you can choose a quality for all streams or for a single one.
- **Live chat, chat replay & heatmap**: show live chat beside live streams, and chat replay beside past Kick and YouTube streams in step with playback (also after seeking). Past Kick streams show a **chat activity heatmap** along the seek bar so you can jump straight to busy moments. Put chat at the left or right side (the video makes room) or float it over the video in any corner, choose how much of the screen it takes, put Kick chat replay over the video with a clear background, and hide messages that are only emotes or emoji. All of these are in Settings → Chat and in the options while you watch.
- **Following, past streams, follow groups & go-live alerts**: channels you follow appear in **Live now** when streaming and their recent past streams appear in **Past streams** right on the home screen (newest first, with progress bars and time left). Follow channels from search or their page, or **add a whole list at once**: type names separated by commas for each service in Settings or from your phone or computer, paste channel links, or import your YouTube subscriptions from Google Takeout (or a NewPipe, LibreTube or FreeTube export), Kick's followed list, or a saved Rumble subscriptions page. Names and pictures fill in automatically. Organise followed channels into custom **groups** that each appear as their own row on the home screen, and turn on optional go-live pop-up alerts in Settings.
- **Search & browse**: one screen to search channels by name and browse live streams by category. Leave the box empty to pick a category, or type a game or topic to see matching channels and the live streams about it. Filter by service, show only channels you follow (and the categories they're live in now), and pick a stream language (Kick and Twitch say what language a stream is in). **Recent searches** are saved for quick repeat lookups.
- **Side menu**: press ◀ at the left edge of the home screen (or Back) to open the menu: Home, Search & browse, Stats, Phone & computer, Settings, Refresh, and **Jump to** any row on the home screen. ▶ goes back to where you were.
- **Recently watched**: Rewind keeps track of the last streamers you watched (live, past streams or multi-view) in a **Recently watched** row on the home screen, even if you haven't followed them yet.
- **Phone & computer page & TV-to-TV Wi-Fi sync**: open **Phone & computer** in the side menu and scan the QR code — or open `http://<tv-ip>:13390/rewind` in any browser on your computer or phone (same network). It's laid out like the TV's Settings, with a section for each part: **Home & remote** (see what's playing on your TV and open it on your device, send a link, search, save to **Watch later**, use the on-screen D-pad remote or computer keyboard arrows, and cycle the **Sleep timer**), **Following** (search, filter by service or group, manage follow groups, bulk hide/unfollow with undo), **Add channels** (by name or imported from other apps and sites), **Twitch** (add your client ID, **sign in with Twitch**, and optionally sign in to the Twitch player for Turbo/ad-free playback), **Keys** (masked inputs with eye toggle and no browser password prompts), **Backup & sync** (automatically find other TVs running Rewind on your home Wi-Fi or Ethernet and copy follows, groups, settings, line-ups, stats and optionally API keys directly TV-to-TV with on-screen confirmation — sign-ins like Twitch stay private on each TV so you sign in separately on each device; also available in **Settings → Keys & phone → Sync with another TV**), **Stats** and **About & updates**. The top shows which TV you're controlling, and if the TV stops answering the page shows how to reconnect and reconnects by itself.
- **Choose your services**: Settings → Services picks whose streams appear in Continue watching, Live now, Past streams, Following, Recently watched, search & browse and multi-view.
- **Arrange the home screen**: Settings → Home screen puts the rows in the order you like and hides the ones you don't use. Past streams you haven't opened yet from the last day are marked **NEW**, and Live now can be ordered by most viewers, most recently started, or name.
- **Your stats**: **Stats** in the side menu shows your watch time today, over the last 7 and 30 days and in total, your streak of days in a row, the last two weeks as a chart, time by service, live vs past vs multi-view, your most watched channels and categories, and the hours you watch most. Channel pages show how long you've watched that channel, a short recap of your week appears on the first visit of a new week, and an optional daily reminder pops up once you've watched a set number of hours. Stats stay on your TV and go into your backup.
- **Make it yours**: choose the language of live streams in lists, what Rewind opens with (home, the last live channel you watched, or a saved multi-view line-up), the highest quality for single streams (handy on slower connections), the catch-up speed, the chat text size, and hide channels you never want suggested in Categories, live lists or channel zapping.
- **Settings**: sections down the left (Services, Home screen, Watching, Live streams, Chat, Add channels, Twitch, Keys & phone, Stats, About & updates) and their settings on the right: ▲▼ picks a section, ▶ goes into it, OK changes a setting, ◀ or Back returns to the list.
- **Updates**: Settings → About & updates checks for a newer Rewind (also once a day by itself) and installs it after you confirm; your follows, settings and keys stay. Rewind opens again by itself after an update once it's allowed to *Display over other apps* (on Fire TV and Google TV: `adb shell appops set app.rewind SYSTEM_ALERT_WINDOW allow`).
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
| Past stream | ◀ ▶ | Seek by your chosen step (10/15/30 s; hold for bigger steps up to 2 min) |
| Past stream | Rewind / Fast-forward | Seek 1 min |
| Past stream | ▲ ▼ | Show progress (chat heatmap on Kick & gold bookmark ticks) |
| Past stream | Hold OK / Menu | Options: play/pause, jump to live (while the stream is still live), start from the beginning, jump ahead / to time, speed, catch up to live, sleep timer (15–90 min or end of video), bookmark spot / jump to bookmarks, dim screen, stream info (Rumble), chat replay, open on your phone, mark watched, add stream, open the channel |
| Live stream | ◀ | Rewind through the stream (hold for bigger steps, OK plays from there, Back returns to live) |
| Live stream | OK / ▲ ▼ ▶ | Channel bar: + Add stream, From the start, Past streams |
| Live stream | Hold OK / Menu | Options: add a stream (instantly over the video), switch channel, watch from the start, past streams, live chat, dim screen, stream info (Kick & Rumble), sleep timer, chat on your phone (QR), open on your phone, follow |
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

- **Add channels by name**: in **Settings → Add channels**, type names separated by commas in the box for each service (for example `channelname, anotherchannel`, or `@channelhandle` for YouTube) and choose **Add**. The same boxes are on the phone & computer page, which is easier to type on. Twitch names can be added once Twitch is set up (your client ID, then sign in); until then the Twitch box says what's needed.
- **Import from a computer or phone**: open `http://<tv-ip>:13390/rewind` in a browser on the same network while Rewind is open on the TV (the address is under **Phone & computer** in the side menu) and open **Add channels**:
  - **YouTube**: at <a href="https://takeout.google.com/takeout/custom/youtube" target="_blank" rel="noopener noreferrer">takeout.google.com</a>, choose *All YouTube data included*, keep only **subscriptions**, export, and choose `subscriptions.csv` from the download. A NewPipe, LibreTube or FreeTube subscriptions export works too.
  - **Kick**: open <a href="https://kick.com/api/v2/channels/followed-page" target="_blank" rel="noopener noreferrer">kick.com/api/v2/channels/followed-page</a> in a tab where you're signed in to Kick, copy all (`Ctrl+A`, `Ctrl+C`), and paste it into the import box.
  - **Twitch**: once you've signed in to Twitch, choose **Import my Twitch follows** on the page's **Twitch** section (also in **Settings → Twitch → Import my follows**) to follow the same channels in Rewind. Or open <a href="https://www.twitch.tv/directory/following/channels" target="_blank" rel="noopener noreferrer">twitch.tv/directory/following/channels</a> while signed in, scroll to the bottom until every channel has loaded, save the page (`Ctrl+S`), and choose that `.html` file.
  - **Rumble**: open <a href="https://rumble.com/account/subscriptions" target="_blank" rel="noopener noreferrer">rumble.com/account/subscriptions</a> while signed in to Rumble, save the page (`Ctrl+S`), and choose that `.html` file.
  - **Twitch**: once Twitch is set up, choose *Twitch usernames* in the list and paste the names, one per line or separated by commas.
  - Or paste any list of Kick, Twitch, YouTube or Rumble channel links.
- **API keys**: enter them from a computer or phone, no rebuilding needed:
  1. On the TV, open **Phone & computer** in the side menu (or **Settings → Keys & phone → Phone & computer page**). Note the address shown under the QR code, e.g. `192.168.1.50:13390/rewind`.
  2. On a computer or phone on the same network, open `http://192.168.1.50:13390/rewind` (keep Rewind open on the TV).
  3. Open **Keys**, paste the keys, and click **Save keys**. They're stored only on your TV, kept when Rewind updates, and can optionally be included in a backup to copy to another TV. **Show key values** (on the page, or in Settings → Keys & phone on the TV) shows what's saved.

  If you build the APK yourself, your Twitch client ID can also go in `~/.config/rewind/keys.properties`, outside the repository, so it's compiled into the app (then nobody using that APK has to enter a client ID; they just sign in to Twitch):

```properties
TWITCH_CLIENT_ID=...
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
4. Open `http://<tv-ip>:13390/rewind` in your computer's browser while Rewind is open on the TV, go to **Twitch**, paste the Client ID and click **Save**.
5. Sign in, either on the page (**Sign in with Twitch**: it shows a code and a button to <a href="https://www.twitch.tv/activate" target="_blank" rel="noopener noreferrer">twitch.tv/activate</a> with the code filled in) or on the TV (**Settings → Twitch → Sign in to Twitch**: scan the QR code or visit twitch.tv/activate and enter the code shown).
6. On Twitch, sign in if asked, check the code and choose **Authorize**. Within a few seconds Rewind says you're signed in, and it stays signed in.

The same steps are in the app: **Settings → Twitch → How to set up Twitch**, and on the page's Twitch section.

If you have **Twitch Turbo** or channel subscriptions, you can also optionally sign in to the TV's Twitch player under **Settings → Twitch → Sign in to Twitch player** (or from the website's Twitch tab) so your Turbo and channel subs play ad-free. You can type your username and password from the phone & computer page's **Home & remote** tab with *Hide what I type* checked; cookies stay only on your TV.

## Installing

On a Fire TV or Android TV with the **Downloader** app, enter the code **8683997** (or open <a href="https://aftv.news/8683997" target="_blank" rel="noopener noreferrer">aftv.news/8683997</a> in any browser). It downloads the latest <a href="https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk" target="_blank" rel="noopener noreferrer">Rewind.apk</a>:

```
https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk
```

Or with adb: `adb install -r Rewind.apk`. New versions install over the old one and keep your follows, places, settings and keys; Rewind can also update itself from **Settings → About & updates**.

## Building

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Privacy

Rewind does not track you and never sends your information anywhere. There are no ads, no analytics, no telemetry, and no Rewind servers.

- **Everything stays on your TV**: your followed channels, follow groups, watch history, resume positions, Watch later queue, bookmarks, stats, settings, and API keys are stored locally on your device.
- **Local-only companion page**: the phone & computer page (`http://<tv-ip>:13390/rewind`) runs directly on your TV over your home Wi-Fi network and is never sent through an external server.
- **Direct connections only**: Rewind only connects directly to Kick, Twitch, YouTube and Rumble to load streams and channel data, and to GitHub when checking for app updates.

## License

Rewind is released under the [PolyForm Noncommercial License 1.0.0](LICENSE.md). You're free to use, study, change and share it for any noncommercial purpose; selling it or using it commercially isn't permitted. Streams, channel names and pictures belong to their creators and to Kick, Twitch, YouTube and Rumble.
