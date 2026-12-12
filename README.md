# Rewind

A lightweight Android TV / Google TV / Fire TV app for watching **Kick, Odysee, Rumble, Twitch, Vaughn Live and YouTube** with a remote, all mixed together. It remembers where you stopped in every past stream, lets you watch a stream that's still live from its beginning, and plays up to four streams at once, live or past. Everything stays on your TV with zero tracking, and the whole app is under 1 MB.

![Multi-view: all four services live at once — Rumble, Twitch, YouTube and Kick side by side](docs/screenshots/multiview-services.jpg)

| | |
|---|---|
| ![The home screen: Relax (a follow group), Live now and Watch together](docs/screenshots/home.jpg) | ![Multi-view focus layout: one large stream with three beside it](docs/screenshots/multiview-focus.jpg) |
| ![Multi-view grid: four live streams at once](docs/screenshots/multiview.jpg) | ![Options over four streams: change stream, watch this one full screen, remove this stream, watch from the start, past streams and quality](docs/screenshots/multiview-options.jpg) |
| ![Adding a stream right over a full-screen live stream: followed live channels first, search and service filters](docs/screenshots/add-stream.jpg) | ![Search: chess channels from Kick, Rumble, Twitch and YouTube in one list](docs/screenshots/search.jpg) |
| ![The side menu: Home, Search & browse, Stats, Phone & computer, Settings, Refresh and Jump to a row](docs/screenshots/side-menu.jpg) | ![Live stream options: add stream, change stream, watch from the start, past streams, quality and live chat](docs/screenshots/live-options.jpg) |
| ![A channel page: live now, follow, groups and hide, and past streams](docs/screenshots/channel.jpg) | ![Phone & computer: QR code and address for the companion page](docs/screenshots/phone.jpg) |
| ![Settings: sections on the left, Chat's position, size and replay settings on the right](docs/screenshots/settings.jpg) | ![Your stats: watch time, streak, the last two weeks and services](docs/screenshots/stats.jpg) |
| ![The phone & computer page: send links, Watch later, a remote D-pad and the sleep timer](docs/screenshots/web.jpg) | |

## Features

### One home screen for all six services
- **Everything in one place**: **Continue watching**, **Watch later**, **Live now**, **Past streams**, **Following**, your **Follow groups**, **Recently watched**, and **Multi-view line-ups** — each row filtered by service with one press, each card badged by service, live cards showing how long the stream has been live, channels you follow or recently watched marked **LIVE** on every service, past Twitch streams showing a picture from inside the stream, and the details line scrolling into view when it's too long to fit.
- **Per-row service filters**: Filter any row with `All`, `Kick`, `Odysee`, `Rumble`, `Twitch`, `Vaughn`, and `YouTube` pills (with counts). Every row remembers your filter.
- **Custom layout & row controls**: Reorder or hide any home row, set how many **Continue watching** streams to show (`5–50` or no limit), sort **Live now** by viewers, start time, or name, and tune **Past streams** by count (`12–48` per service), age (`1–30 days` or any), and max per service (`3`, `6`, `12`, or no limit). Streams from the last 24 hours are badged **NEW**, and streams you've started are badged **In progress**.
- **Quick side menu**: Press ◀ at the left edge (or **Back**) for Home, Search & browse, Stats, Phone & computer, Settings, Refresh, and **Jump to** any row. **Back** again closes the menu, and once more leaves Rewind.

### Live streams
- **Watch live — or from the start**: Jump straight to live, or on Kick, Rumble, Twitch and YouTube pick **Watch from the start** to play everything streamed so far. Pick a live stream you've already started and choose **Watch live**, **Resume** where you left off, or **Watch from the start**. Kick, Rumble and Vaughn Live streams play in the app's own player.
- **Rewind & catch up**: Press ◀ on Kick, Rumble, Twitch and YouTube live streams to rewind (YouTube keeps the last 12 hours); use **Catch up to live** (`1.25×`–`2×`, customizable) to automatically return to normal speed once you're right at live.
- **Channel zapping & switcher**: Press **CH+ / CH-** to zap through live follows, or open **Change stream** for followed live & past streams plus instant search.
- **Live chat with emotes & phone QR**: Show live chat beside or over the video in any corner and size. Kick and Twitch chat is drawn by the app itself, flowing in smoothly, with each channel's emotes as pictures (Kick's own, Twitch's global and channel emotes, 7TV's global and channel emotes, and BetterTTV's and FrankerFaceZ's on Twitch; animated ones play, and all are loaded as the stream starts and kept on the TV so they show right away), text size, and options to hide emote-only messages, chat bots & `!commands` (Nightbot, StreamElements, Fossabot, BotRix and many more), and everything from usernames you list under **Hidden chatters**. Chatters' badges (moderator, VIP, verified, each Kick channel's own subscriber badges, Kick's level and event badges…) show before their names; turn them off or on with **Chat badges**. Odysee, Vaughn Live and YouTube live chat is drawn by the app too, with the same look and filters, Vaughn's emotes and GIF stickers and YouTube's channel emoji as pictures, and YouTube's owner, moderator and member names in their colours. Every chat setting lives in one **Chat** menu. Or choose **Chat on your phone** there for a QR code that opens the channel and chat on your phone.
- **Quick controls**: Switch stream **Quality** (`Auto`, `Best`, `1080p`, `720p`, `480p`, `360p`) on live and past streams, toggle YouTube **Closed captions**, view **Stream info** (Kick, Rumble & Vaughn Live), or switch to **Audio only**: a black screen with just the sound, and the picture at its lowest quality to save data.

### Past streams & resume
- **Pick up where you left off**: Every past stream — and every live stream you watch — remembers your spot in **Continue watching**, even after a live stream ends (its **LIVE** badge goes once it's over).
- **Watch later**: Hold **OK** on any past stream (or send a link from your phone) to save it to your home screen queue.
- **Hype map**: On Kick past streams, a small graph over the seek bar shows how busy chat was all the way through, with the busiest moments in orange. Turn it on or off in the player's **Chat** menu or **Settings → Chat**.
- **Fast navigation**: Seek with ◀ ▶ (`10`, `15`, or `30 s` steps, accelerating as you hold) and save **Bookmarks** shown as gold ticks on the progress bar. The **Bookmarks** menu adds a bookmark, jumps to one, deletes one (hold **OK** on it), or deletes them all.
- **Playback speed, quality & chat replay**: Watch at `1×`–`2×` (Kick, Rumble, YouTube, and Twitch past streams with chat replay; every stream starts at normal speed), pick the **Quality**, and view synchronized chat replay beside or over past streams (Kick, Twitch, and YouTube; offered when the stream has recorded chat) with emotes, the emote-only filter, and adjustable position (beside or over the video), width, and text size. Kick and Rumble past streams, and Odysee videos, play in the app's own smooth player.
- **Up next & sleep timer**: Automatically plays the channel's next past stream (or next Watch later item) when one finishes, or stops cleanly with the **Sleep timer** (`15 min` to `3 h`, or *End of video*).

### Multi-view
- **Up to 4 streams at once, live or past**: Mix Kick, Rumble, Twitch, and YouTube in **Grid** (equal tiles) or **Focus** (one large main stream + side column) layout.
- **Every stream works the same**: Whether it fills the screen or shares it, each stream keeps its own seek bar, chat, speed, quality and options; live and past streams each get the options that suit them. Choose **Add stream** from any stream — live or past — to watch another beside it. A stream that freezes restarts on its own, right where it was.
- **Instant stream picker**: Add or change streams right over what you're watching — followed live channels appear first, then their recent past streams, plus search across all services.
- **Smart sound & quality**: Only the highlighted stream plays audio; quality scales automatically with stream count, or set a custom quality for all streams or a single tile.
- **Saved line-ups & Watch together**: Save favorite combinations to reopen from Home or cycle with **CH+ / CH-**, and optionally enable a one-click **Watch together** card in **Live now**.

### Following, groups & discovery
- **Follow groups**: Organize followed channels into custom groups that each appear as their own row on the home screen, showing the group's newest streams — who's live first, then the latest past streams (how many in all and per streamer is up to you in **Settings → Home screen**), with service pills like every other row.
- **Easy follow imports**: Follow by name (or `@handle` on Odysee), search, or import existing follows from YouTube (Google Takeout, NewPipe, LibreTube, FreeTube), Kick, Rumble, or your signed-in Twitch account.
- **Search & browse**: Search channels across all services at once, browse popular live streams or each service's own live categories, filter by service, language, or *Following only*, and revisit recent searches.
- **Go-live alerts & hidden channels**: A card pops up when a followed channel goes live; while you're watching, press **OK** to switch to it, hold **OK** to add it beside what you're watching, or **Back** to dismiss it. Hide channels you never want suggested.

### Phone & computer companion
Open **Phone & computer** in the side menu and scan the QR code, or visit `http://<tv-ip>:13390/rewind` on the same network:
- **Remote & send to TV**: See what's playing, send stream links, save to **Watch later**, type into TV inputs, control playback with a D-pad (or keyboard arrow keys), and set the sleep timer.
- **Bulk follow & group manager**: Search, filter by service or group, regroup, hide, or unfollow multiple channels at once — with instant undo.
- **TV-to-TV sync & backups**: Discover other TVs running Rewind on your Wi-Fi or Ethernet and transfer follows, groups, settings, line-ups, and stats directly after confirming on both TVs — or download/restore a JSON backup.
- **Settings from your phone**: Change Rewind's settings from the page's **Settings** tab: languages, services, home screen rows, playback, live streams, chat (including your **Hidden chatters** list), the watch-time reminder and automatic updates. Changes apply on the TV right away.
- **Twitch & API keys**: Sign in to Twitch, enter or clear API keys (hidden until you click the eye icon), and auto-reconnect whenever the TV wakes up.

### Settings, languages, stats & updates
- **13 languages & service toggles**: In **Settings → Language**, choose from 13 interface languages (or follow your TV's language) and the language of live lists; in **Settings → Services**, turn individual services on or off everywhere in the app.
- **Pick from a list**: Settings and player options with several choices (quality, speed, sleep timer, chat position, width and text size, and more) open a short list with the current choice ticked; pick one and you're back where you were.
- **History & privacy controls**: In **Settings → History**, individually clear Continue watching, Recently watched, Watch later, recent searches, all watch history, or reset stats.
- **Watch stats**: Track watch time (today, this week, this month, all time), daily streaks, a two-week chart, and your top services, channels, categories, and hours.
- **In-app updates**: Checks GitHub once a day and updates in place while keeping your follows, settings, and keys.

## Installing

One APK works on Google TV, Android TV and Amazon Fire TV. The latest version is always at the same link (<a href="https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk" target="_blank" rel="noopener noreferrer">Rewind.apk</a>):

```
https://github.com/hcallen/rewind/releases/latest/download/Rewind.apk
```

It also has a short link that's easier to type with a remote: <a href="https://aftv.news/8683997" target="_blank" rel="noopener noreferrer">aftv.news/8683997</a>, or just the code **8683997** in the **Downloader** app.

Once Rewind is installed, later versions can be installed from inside the app under **Settings → About & updates**.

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

Rewind appears in the TV's app row (on Fire TV, under **Your Apps & Games**). New versions install over the old one and keep your follows, places, settings and keys; Rewind can also update itself from **Settings → About & updates** (and reopen automatically after updating once granted *Display over other apps*: `adb shell appops set app.rewind SYSTEM_ALERT_WINDOW allow`).

## Remote controls

| Where | Button | Does |
|---|---|---|
| Lists | OK | Open |
| Home screen | Back | Open the side menu; Back again closes it, and once more leaves Rewind |
| Any card | Menu | Same as holding OK |
| Live card | Hold OK | Open the channel page |
| Followed channel card | Hold OK | Options: watch live, multi-view, open channel, groups, unfollow |
| Recently watched card | Hold OK | Options: watch live, open channel, follow, remove, clear history |
| Recent search chip | Hold OK | Options: search again, remove, clear recent searches |
| Past stream card | Hold OK | Options: watch live (while the stream is still live), play from the beginning, resume, add/remove Watch later, mark as watched, forget position, open channel |
| Past stream | OK / Play-Pause | Pause or play |
| Past stream | ◀ ▶ | Seek by your chosen step (10/15/30 s; hold for bigger steps up to 2 min) |
| Past stream | Rewind / Fast-forward | Seek 1 min |
| Past stream | ▲ ▼ | Show progress (with gold bookmark ticks) |
| Past stream | Hold OK / Menu | Options: add stream, change stream, jump to live (while the stream is still live), start from the beginning, speed, catch up to live, quality, sleep timer (15 min to 3 h, or end of video), bookmarks (add, jump to, delete), audio only, stream info (Kick & Rumble), closed captions (YouTube), chat (show, hype map on Kick, position beside or over the video, width, text size, emote-only messages, bots & !commands, badges on Kick & Twitch), mark watched, open the channel, open on your phone |
| Live stream | ◀ | Kick, Rumble, Twitch & YouTube: rewind through the stream (hold for bigger steps, OK plays from there, Back returns to live) |
| Live stream | OK / Play-Pause | Pause or play: it carries on from where you paused (from the stream's recording after a longer pause, where the channel keeps one); **Jump to live** in the options goes back to now |
| Live stream | ▲ ▼ ▶ | Info bar (channel, title, viewers) |
| Live stream | Hold OK / Menu | Options: add stream (instantly over the video), change stream, jump to live (when you're behind), watch from the start, past streams, quality, chat (show, position beside or over the video, width, text size, emote-only messages, bots & !commands, badges on Kick & Twitch, and a QR code to chat on your phone), audio only, stream info (Kick, Rumble & Vaughn Live), sleep timer, follow, open on your phone; each stream shows the options its service offers |
| Live stream | CH+ / CH- | Zap to the next / previous live stream |
| Multi-view | ◀ ▲ ▼ ▶ | Pick a stream (it gets the sound and the chat); while its progress bar shows, ◀ ▶ seek it |
| Multi-view | OK | Pause or play the picked stream |
| Multi-view | Mute | Mute or unmute all streams |
| Multi-view | CH+ / CH- | Cycle through saved line-ups |
| Multi-view | Hold OK / Menu | The picked stream's options, plus: watch this one full screen, remove this stream, put in main view, grid or focus layout, quality for all streams, mute all, save/load line-ups |
| Multi-view | Back | Carry on with the picked stream full screen; if you opened the streams together (**Watch live together** or a saved line-up), go back to where you came from |
| Options panel | ▲ ▼, OK | Move, choose; ◀ or Back closes |

## Following channels & API keys

Kick, Odysee, Rumble, Vaughn Live and YouTube work right away, with no account and no setup; Twitch takes a one-time setup (below). Bring in the channels you follow by name or from a list, with no accounts involved.

- **Add channels by name**: in **Settings → Add channels**, type names separated by commas in the box for each service (for example `channelname, anotherchannel`, or `@channelhandle` for YouTube and Odysee) and choose **Add**. The same boxes are on the phone & computer page, which is easier to type on. Twitch names can be added once Twitch is set up (your client ID, then sign in); until then the Twitch box says what's needed.
- **Import from a computer or phone**: open `http://<tv-ip>:13390/rewind` in a browser on the same network while Rewind is open on the TV (the address is under **Phone & computer** in the side menu) and open **Add channels**:
  - **Kick**: on a computer, open <a href="https://kick.com/following" target="_blank" rel="noopener noreferrer">kick.com/following</a> while signed in to Kick and choose **Channels**, scroll to the bottom until every channel has loaded, save the page (`Ctrl+S`), and choose that `.html` file.
  - **Rumble**: open <a href="https://rumble.com/account/subscriptions" target="_blank" rel="noopener noreferrer">rumble.com/account/subscriptions</a> while signed in to Rumble, save the page (`Ctrl+S`), and choose that `.html` file.
  - **Twitch**: once you've signed in to Twitch, choose **Import my Twitch follows** on the page's **Twitch** section (also in **Settings → Twitch → Import my follows**) to follow the same channels in Rewind. Or open <a href="https://www.twitch.tv/directory/following/channels" target="_blank" rel="noopener noreferrer">twitch.tv/directory/following/channels</a> while signed in, scroll to the bottom until every channel has loaded, save the page (`Ctrl+S`), and choose that `.html` file — or choose *Twitch usernames* and paste names one per line or separated by commas.
  - **YouTube**: at <a href="https://takeout.google.com/takeout/custom/youtube" target="_blank" rel="noopener noreferrer">takeout.google.com</a>, choose *All YouTube data included*, keep only **subscriptions**, export, and choose `subscriptions.csv` from the download. A NewPipe, LibreTube or FreeTube subscriptions export works too.
  - Or paste any list of Kick, Odysee, Rumble, Twitch, Vaughn Live or YouTube channel links.
- **API keys**: enter them from a computer or phone, no rebuilding needed:
  1. On the TV, open **Phone & computer** in the side menu (or **Settings → Keys & phone → Phone & computer page**). Note the address shown under the QR code, e.g. `192.168.1.50:13390/rewind`.
  2. On a computer or phone on the same network, open `http://192.168.1.50:13390/rewind` (keep Rewind open on the TV).
  3. Open **Keys**, paste the keys, and click **Save keys**. They're stored only on your TV, kept when Rewind updates, and can optionally be included in a backup to copy to another TV. Click the **eye icon** on the page (or enable **Show key values** in Settings → Keys & phone on the TV) to view a saved key, or **Remove saved key** to clear it.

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

## Building

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Privacy

Rewind does not track you and never sends your information anywhere. There are no ads, no analytics, no telemetry, and no Rewind servers. Rewind itself collects nothing about you.

- **Everything stays on your TV**: your followed channels, follow groups, watch history, resume positions, Watch later queue, bookmarks, stats, settings, and API keys are stored locally on your device.
- **Local-only companion page**: the phone & computer page (`http://<tv-ip>:13390/rewind`) runs directly on your TV over your home Wi-Fi network and is never sent through an external server.
- **Direct connections only**: Rewind only connects directly to Kick, Odysee, Rumble, Twitch, Vaughn Live and YouTube to load streams and channel data, to 7TV, BetterTTV and FrankerFaceZ for chat emotes, and to GitHub when checking for app updates.
- **Ads come from the services**: Rewind adds no ads of its own. Any ads you see, such as ad breaks in Twitch or YouTube streams, are put there by the streaming service itself.
- **The services keep their own records**: like any website or app you watch them in, those services see the requests sent to them (such as your IP address and what you watch) and may keep their own records under their own privacy policies. Rewind sends them only what's needed to load what you ask for.

## License

Rewind is released under the [PolyForm Noncommercial License 1.0.0](LICENSE.md). You're free to use, study, change and share it for any noncommercial purpose; selling it or using it commercially isn't permitted. Streams, channel names and pictures belong to their creators and to Kick, Odysee, Rumble, Twitch, Vaughn Live and YouTube.
