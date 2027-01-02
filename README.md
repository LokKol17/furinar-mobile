<div align="center">

<img src="docs/imagens/icone.png" width="120" alt="" />

# Furinar for Android

**Your music, your server and your videos, in the colors of the cover.**

[![Version](https://img.shields.io/github/v/release/LokKol17/furinar-mobile?include_prereleases&style=flat-square&color=3da9d6&label=version)](https://github.com/LokKol17/furinar-mobile/releases)
![Android 8.0 or newer](https://img.shields.io/badge/Android-8.0%20or%20newer-3da9d6?style=flat-square)
![3 MB](https://img.shields.io/badge/APK-3%20MB-0b1a2b?style=flat-square)
![Kotlin and Compose](https://img.shields.io/badge/Kotlin%20%2B%20Compose-c9a050?style=flat-square)
[![License](https://img.shields.io/badge/license-BSD--3--Clause-lightgrey?style=flat-square)](LICENSE)

**[⬇ Download the APK](https://github.com/LokKol17/furinar-mobile/releases)** &nbsp;·&nbsp; [How to install](#install) &nbsp;·&nbsp; [For Windows and Linux](https://github.com/LokKol17/furinar)

English | [Português](README.pt-BR.md)

<br>

<img src="docs/imagens/en/inicio.webp" width="31%" alt="Home, with the song that is playing, a button that shuffles the whole library, and cards for genres and decades" />
&nbsp;
<img src="docs/imagens/en/demo.webp" width="31%" alt="Opening a song from a playlist, swiping through covers while the colors follow, and lyrics filling word by word" />
&nbsp;
<img src="docs/imagens/en/player.webp" width="31%" alt="The player: the cover fades into its own reflection, and the progress bar is a wave shaped by the loudness of the song" />

</div>

## Free, and only about music

Furinar plays the songs on your phone and the ones on your Navidrome or Subsonic server, in a single library. No ads, no account, no tracking, in an app of about 3 MB.

The whole app takes its colors from the cover. And the progress bar, called **Maré** ("tide" in Portuguese), is the song itself: its waves rise and fall with the loudness, so you can see the quiet verse and the big chorus before you get there.

It's the Android sibling of [Furinar for Windows and Linux](https://github.com/LokKol17/furinar). It's still a preview, on its way to 1.0.

## Highlights

<table>
<tr>
<td width="27%"><img src="docs/imagens/en/playlist.webp" alt="A playlist, with its covers reflected in the water and a big shuffle button" /></td>
<td>

### Open it and hit shuffle

One tap shuffles your whole library, or just your favorites, a genre or a decade.

- Artists are spread apart, and what you heard recently is left for later
- Shuffled by accident? **Undo** brings the old queue back, at the same spot
- Keep a song out of shuffle, or make another come up more often
- A quick settings button shuffles everything without opening the app
- When the queue ends, similar songs from your own library follow
- Search forgives typos: "Bethoven" finds Beethoven
- **Your recap** of each month and year becomes a card to share, made on the phone itself

</td>
</tr>
</table>

<table>
<tr>
<td>

### Lyrics that sing along

They fill **line by line, or word by word** when the file has the timing. Tap a line to jump to it.

- From the file itself, from a folder of `.lrc` files, from your server or from [LRCLIB](https://lrclib.net)
- Over music videos too
- A song without lyrics shows its cover instead of an empty screen

</td>
<td width="27%"><img src="docs/imagens/en/letra.webp" alt="Synced lyrics, with the current line filling as it is sung" /></td>
</tr>
</table>

<table>
<tr>
<td width="50%"><img src="docs/imagens/servidor.webp" alt="A song list where icons tell what is on the server, what was downloaded and what is on the phone" /></td>
<td>

### Phone and server, one library

Connect to **Navidrome** or any server with the Subsonic API. A song that is in both places shows up once, and plays from the phone.

- Download songs, albums and playlists to **play offline**
- What you've played stays too, up to a limit you choose
- Your password is never stored, only an encrypted token

</td>
</tr>
</table>

### Music videos, with lyrics over them

MP4, MKV, WebM and AVI from the folders you pick, in full screen.

<img src="docs/imagens/video.webp" width="100%" alt="A music video in full screen with lyrics over it" />

### For those who look under the hood

- **Your files, untouched.** The server sends the original, never a converted copy
- **Even volume, done right.** ReplayGain, plus Opus's own `R128` tags, brought to the same reference
- **The waves are measured, not drawn.** The phone decodes each song to work out its loudness, once
- **Careful with your login.** The token never goes in an address, where it could end up in logs, and redirects are refused
- **No trackers to find.** No ad, analytics or crash reporting library in the APK. The code is all here

<details>
<summary><b>Every feature</b></summary>

### Playback
- Gapless, with optional crossfade
- Volume leveling (ReplayGain)
- Ten-band equalizer with presets, and speed from 0.5× to 2×
- Sleep timer
- Home screen widget, lock screen, headset buttons and Android Auto

### Library
- Songs, playlists, artists, genres, albums and videos
- Genres and decades can be crossed: nineties jazz, say
- Playlists you can reorder, and `.m3u8` and `.m3u` import
- Folders you don't want can be left out

### Server
- Navidrome and others with the Subsonic API
- The next song is fetched ahead, so there's no gap
- Play counts sent back to the server, if you want

### Your data
- Playlists, favorites, play counts and settings saved to a file, to restore on another phone
- Last.fm and ListenBrainz
- In English and Portuguese

</details>

## Install

You need Android 8.0 or newer.

1. On your phone, open the [releases page](https://github.com/LokKol17/furinar-mobile/releases) and download `furinar-android.apk` from the latest version.
2. Open the file. Android asks you to allow your browser to install apps; that's normal for apps from outside the Play Store.
3. Open Furinar and allow access to your music. To add a server, go to **Settings › Music server**.

**To update**, install the new version over the old one: nothing is lost. Furinar tells you when there is one.

Something wrong, or an idea? In the app, tap **Settings › Report a problem or idea**, or open an [issue](https://github.com/LokKol17/furinar-mobile/issues).

## What goes online

Furinar has no server of its own, and it only talks to these:

| Service | What for | What is sent | When |
|---|---|---|---|
| LRCLIB | Lyrics | title, artist, album and duration | When a song has no lyrics of its own. On by default, and can be turned off |
| GitHub | New version notice | nothing about you or your music | Once a day. On by default, and can be turned off |
| Your music server | Songs, playlists and covers | username and token, and what you open or play | If you connect one |
| Last.fm and ListenBrainz | Listening history | the songs you play | If you connect them |

It asks for access to audio files and nothing else. For videos and `.lrc` files, it only sees the folders you choose. The server token is encrypted on the phone and left out of backups. On a server without HTTPS, it crosses the network in the clear.

## For developers

<details>
<summary>Build and test</summary>

You need JDK 21 and the Android SDK.

```sh
./gradlew :nucleo:test            # lyrics, colors, server protocol: plain JVM, takes seconds
./gradlew :app:assembleDebug      # the app
```

`nucleo` holds the logic that doesn't need Android, and `app` holds the rest: Kotlin, Jetpack Compose and Media3. The code and its comments are in Portuguese.

Without a signing key, `:app:assembleRelease` builds a preview that installs next to the published app. The design document is [`docs/DESENHO.md`](docs/DESENHO.md), and publishing is described in [`docs/PUBLICAR.md`](docs/PUBLICAR.md), both in Portuguese.

</details>

## License and credits

[BSD 3-Clause](LICENSE): use, change and share it freely, as long as you keep the credit to the original project. Typeface: [Familjen Grotesk](https://github.com/Familjen/Familjen-Grotesk), SIL Open Font License. The songs, artists and covers in the images are made up.

Inspired by **Furina**, from *Genshin Impact*. This is a fan project, not affiliated with HoYoverse.
