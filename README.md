# Rewind

A lightweight Android TV / Google TV / Fire TV app for watching **Kick, Rumble, Twitch and YouTube** with a remote, all mixed together. It remembers where you stopped in every past stream, lets you watch a stream that's still live from its beginning, and plays up to four live streams at once. Everything stays on your TV with zero tracking, and the whole app is under 1 MB.

![Multi-view: all four services live at once — Rumble, Twitch, YouTube and Kick side by side](docs/screenshots/multiview-services.jpg)

| | |
|---|---|
| ![The home screen: Relax (a follow group), Live now and Watch together](docs/screenshots/home.jpg) | ![Multi-view focus layout: one large stream with three beside it](docs/screenshots/multiview-focus.jpg) |
| ![Multi-view grid: four live streams at once](docs/screenshots/multiview.jpg) | ![Multi-view options: change, add or remove a stream, layout, saved line-ups and quality](docs/screenshots/multiview-options.jpg) |
| ![Adding a stream right over a full-screen live stream: followed live channels first, search and service filters](docs/screenshots/add-stream.jpg) | ![Search: chess channels from Kick, Rumble, Twitch and YouTube in one list](docs/screenshots/search.jpg) |
| ![The side menu: Home, Search & browse, Stats, Phone & computer, Settings, Refresh and Jump to a row](docs/screenshots/side-menu.jpg) | ![Live stream options: add a stream, switch channel, watch from the start, past streams, live chat, dim screen](docs/screenshots/live-options.jpg) |
| ![A channel page: live now, follow, groups and hide, and past streams](docs/screenshots/channel.jpg) | ![Phone & computer: QR code and address for the companion page](docs/screenshots/phone.jpg) |
| ![Settings: sections on the left, Chat's position, size and replay settings on the right](docs/screenshots/settings.jpg) | ![Your stats: watch time, streak, the last two weeks and services](docs/screenshots/stats.jpg) |
| ![The phone & computer page: send links, Watch later, a remote D-pad and the sleep timer](docs/screenshots/web.jpg) | |

## Features

### Home screen
- **Every service in one place**: Continue watching, Watch later, Live now, Past streams, Following, your follow groups, Recently watched and saved multi-view line-ups, each card marked with its service.
- **Filter any row by service**: rows with more than one service get pills (`All`, `Kick`, `Rumble`, `Twitch`, `YouTube`, with counts) on Continue watching, Watch later, Live now (showing every service you follow, including 0 counts), Past streams, Following and Recently watched. Each row remembers your choice.
- **Your layout & Past streams controls**: put rows in any order and hide the ones you don't use (Settings → Home screen), and tune the **Past streams** row (how many streams: 12/24/36/48, how far back: any time or 1–30 days, and max per service: no limit or 3/6/12). Past streams from the last day are marked **NEW**; Live now sorts by viewers, start time or name.
- **Side menu**: press ◀ at the left edge (or Back) for Home, Search & browse, Stats, Phone & computer, Settings, Refresh and **Jump to** any row.

### Watching past streams
- **Pick up where you left off**: every past stream and live stream remembers where you stopped. Continue watching takes you straight back, even to a live stream that has since ended.
- **Watch later**: hold OK on any past stream, or send a link from your phone, to queue it on the home screen.
- **Move around quickly**: seek with ◀ ▶ (10, 15 or 30 s steps), **Jump ahead** (+5, +15, +30 min, halfway or the beginning), and **Bookmarks** shown as gold ticks on the progress bar.
- **Speed & quality**: 1× to 2× on Kick, Rumble and YouTube (with a default speed of your choice), and pick stream **Quality** (`Auto`, `1080p`, `720p`, `480p`, `360p`) right from the options while watching.
- **Closed captions**: on or off for YouTube (Settings → Watching, or from the options while watching). Off by default.
- **Up next**: when a stream ends, Rewind plays the channel's next past stream or your next Watch later item.
- **Sleep timer & dim screen**: stop after 15 to 90 minutes or at the end of the video; dim the screen to just listen.

### Watching live
- **Join live, or from the start**: live streams open at the newest point; **From the start** plays everything streamed so far.
- **Rewind live**: press ◀ during a live Kick or Rumble stream to go back; ▶ to the end or Back returns to live.
- **Catch up to live**: plays at 1.5× until you're back at live.
- **Zap channels**: **CH+ / CH-** steps through followed channels that are live, and **Switch channel** lets you search any streamer.
- **Quality, stream info & dim screen**: change video **Quality** directly from the live options, show stream info on Kick and Rumble, or dim the screen to listen with a black screen.
- **Chat**: live chat beside or over the video in any corner, at the size you like, plus chat replay beside past streams. Hide emote-only messages and change the text size.
- **Chat or watch on your phone**: a QR code opens the channel's chat, or this exact moment of the stream, on your phone.

### Multi-view
- **Up to four streams at once** from any mix of services, in **Grid** or **Focus** layout.
- **Add or change streams** over a full-screen stream or inside multi-view: followed live channels come first, then their recent past streams, or search anyone.
- **Save line-ups** and reopen them from the home screen or with CH+ / CH-.
- **Sound and quality**: the highlighted stream has the sound, and quality adjusts to how many streams are playing. Choose a quality for all streams or just one.
- **Watch together**: an optional Live now card that opens your live follows in multi-view with one click.

### Following & finding channels
- **Follow from anywhere**: search, channel pages, or a list of names separated by commas.
- **Import your follows**: YouTube subscriptions (Google Takeout, NewPipe, LibreTube, FreeTube), Kick's followed list, a saved Rumble subscriptions page, or your Twitch follows once signed in.
- **Groups**: organise follows into groups that each get their own home row.
- **Search & browse**: search channels on every service, browse popular live streams or each service's own live categories (select the active category again to return to popular live streams), filter by service, show only channels you follow, and pick a stream language.
- **Go-live alerts**: optional pop-ups when a channel you follow starts streaming.
- **Hide channels** you never want to see in lists or suggestions.

### Phone & computer page
Open **Phone & computer** in the side menu and scan the QR code, or go to `http://<tv-ip>:13390/rewind` on the same Wi-Fi. It's laid out like the TV's Settings:
- **Home & remote**: see what's playing, send a link or search to the TV, save to Watch later, use the D-pad remote (or your keyboard's arrow keys) and set the sleep timer.
- **Following**: search, filter by service or group, hide, unfollow or regroup many channels at once, with undo.
- **Add channels**, **Twitch** sign-in, **Keys** (hidden until you click the eye icon), **Stats**, and **About & updates**.
- **Backup & sync**: save a backup, or find other TVs running Rewind on your network and copy your follows and settings to them after you confirm on both screens.
- It shows which TV you're controlling, and reconnects by itself if the TV goes to sleep.

### Settings, languages, history, stats & updates
- **Settings**: sections on the left (Services, Home screen, Watching, Live streams, Chat, Add channels, Twitch, Keys & phone, History, Stats, About & updates), settings on the right.
- **Choose your services & language**: show only the services you use everywhere in the app, and choose from **13 languages** (or follow your TV's language) in Settings → Services → Language.
- **History management**: in Settings → History, individually clear Continue watching, Recently watched, Watch later, recent searches, all watch history, or reset stats (each with confirmation).
- **Your stats**: watch time today, this week, this month and overall, your streak, a two-week chart, and your top channels, categories and hours.
- **Updates**: Rewind checks for a new version once a day and installs it when you say so. Your follows, settings and keys stay, and Rewind reopens by itself afterwards (once it's allowed to *Display over other apps*: `adb shell appops set app.rewind SYSTEM_ALERT_WINDOW allow`).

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
| Past stream | ▲ ▼ | Show progress (with gold bookmark ticks) |
| Past stream | Hold OK / Menu | Options: play/pause, jump to live (while the stream is still live), start from the beginning, jump ahead / to time, speed, catch up to live, quality, sleep timer (15–90 min or end of video), bookmark spot / jump to bookmarks, dim screen, stream info (Rumble), closed captions (YouTube), chat replay, open on your phone, mark watched, add stream, open the channel |
| Live stream | ◀ | Rewind through the stream (hold for bigger steps, OK plays from there, Back returns to live) |
| Live stream | ▲ ▼ ▶ | Info bar (channel, title, viewers; press OK while visible to open options) |
| Live stream | OK (with bar) / Hold OK / Menu | Options: add a stream (instantly over the video), switch channel, watch from the start, past streams, quality, live chat, dim screen, stream info (Kick & Rumble), sleep timer, chat on your phone (QR), open on your phone, follow |
| Live stream | CH+ / CH- | Zap to the next / previous live stream |
| Multi-view | ◀ ▲ ▼ ▶ | Pick a stream (it gets the sound) |
| Multi-view | OK | Change the picked stream |
| Multi-view | Mute | Mute or unmute all streams |
| Multi-view | CH+ / CH- | Cycle through saved line-ups |
| Multi-view | Hold OK / Menu | Options: put in main view, change/add/remove stream, grid or focus layout, save/load line-ups, quality, mute all, sleep timer, full screen, from the start, follow |
| Multi-view | Back | Carry on with the picked stream full screen |
| Options panel | ▲ ▼, OK | Move, choose; ◀ or Back closes |

## Following channels & API keys

Kick, Rumble and YouTube work right away, with no account and no setup; Twitch takes a one-time setup (below). Bring in the channels you follow by name or from a list, with no accounts involved.

- **Add channels by name**: in **Settings → Add channels**, type names separated by commas in the box for each service (for example `channelname, anotherchannel`, or `@channelhandle` for YouTube) and choose **Add**. The same boxes are on the phone & computer page, which is easier to type on. Twitch names can be added once Twitch is set up (your client ID, then sign in); until then the Twitch box says what's needed.
- **Import from a computer or phone**: open `http://<tv-ip>:13390/rewind` in a browser on the same network while Rewind is open on the TV (the address is under **Phone & computer** in the side menu) and open **Add channels**:
  - **Kick**: open <a href="https://kick.com/api/v2/channels/followed-page" target="_blank" rel="noopener noreferrer">kick.com/api/v2/channels/followed-page</a> in a tab where you're signed in to Kick, copy all (`Ctrl+A`, `Ctrl+C`), and paste it into the import box.
  - **Rumble**: open <a href="https://rumble.com/account/subscriptions" target="_blank" rel="noopener noreferrer">rumble.com/account/subscriptions</a> while signed in to Rumble, save the page (`Ctrl+S`), and choose that `.html` file.
  - **Twitch**: once you've signed in to Twitch, choose **Import my Twitch follows** on the page's **Twitch** section (also in **Settings → Twitch → Import my follows**) to follow the same channels in Rewind. Or open <a href="https://www.twitch.tv/directory/following/channels" target="_blank" rel="noopener noreferrer">twitch.tv/directory/following/channels</a> while signed in, scroll to the bottom until every channel has loaded, save the page (`Ctrl+S`), and choose that `.html` file.
  - **YouTube**: at <a href="https://takeout.google.com/takeout/custom/youtube" target="_blank" rel="noopener noreferrer">takeout.google.com</a>, choose *All YouTube data included*, keep only **subscriptions**, export, and choose `subscriptions.csv` from the download. A NewPipe, LibreTube or FreeTube subscriptions export works too.
  - **Twitch**: once Twitch is set up, choose *Twitch usernames* in the list and paste the names, one per line or separated by commas.
  - Or paste any list of Kick, Rumble, Twitch or YouTube channel links.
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
- **Direct connections only**: Rewind only connects directly to Kick, Rumble, Twitch and YouTube to load streams and channel data, and to GitHub when checking for app updates.

## License

Rewind is released under the [PolyForm Noncommercial License 1.0.0](LICENSE.md). You're free to use, study, change and share it for any noncommercial purpose; selling it or using it commercially isn't permitted. Streams, channel names and pictures belong to their creators and to Kick, Rumble, Twitch and YouTube.
