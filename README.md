<div align="center">

<img src="docs/imagens/icone.png" width="112" alt="" />

# Furinar for Android

**Your music, your server and your videos, in the colors of the cover.**

English | [Português](README.pt-BR.md)

<img src="docs/imagens/player.webp" width="24%" alt="The player: the cover fades into its own reflection, and the progress bar is the waterline, shaped by the loudness of the song" />
<img src="docs/imagens/letra.webp" width="24%" alt="Synced lyrics filling as they are sung" />
<img src="docs/imagens/playlist.webp" width="24%" alt="A playlist, with its covers reflected in the water and the shuffle button" />
<img src="docs/imagens/inicio.webp" width="24%" alt="Home, with the last song, the shuffle button and recent songs" />

<img src="docs/imagens/video.webp" width="97%" alt="A music video in full screen with lyrics over it" />

</div>

Furinar is a free music player. It plays the songs on your phone and the ones on your Navidrome or Subsonic server, in a single library. No ads, no account, no tracking. It's the Android sibling of [Furinar for Windows and Linux](https://github.com/LokKol17/furinar).

## What it does

- **Follows the cover.** Background, buttons and the widget take their colors from the album you're playing.
- **Shuffles in one tap.** Your whole library, or just your favorites, a genre or a decade. Shuffle spreads artists apart and leaves what you heard recently for later.
- **Maré, the progress bar.** Its waves rise and fall with the loudness of the song, so you can see the quiet verse and the big chorus before you get there.
- **Forgiving search.** "Bethoven" finds Beethoven, and the best match comes with a play button.
- **Synced lyrics.** From the file itself, from `.lrc` files, from your server or from [LRCLIB](https://lrclib.net). Tap a line to jump to it.
- **One library.** A song that is both on the phone and on the server shows up once, and plays from the phone.
- **Works offline.** Download songs, albums and playlists. Songs you've played stay too, up to a limit you choose.
- **Music videos.** MP4, MKV, WebM and AVI from the folders you pick, in full screen, with lyrics over them.
- **Genres and decades.** Browse by either, or cross them: nineties jazz, say.
- **Keeps playing.** When the queue ends, similar songs from your own library follow. It's worked out on the phone, and one tap turns it off.
- **Your sound.** Ten-band equalizer with presets, and playback speed from 0.5× to 2×.
- **Your data is yours.** Save playlists, favorites, play counts and settings to a file, and restore them on another phone.
- **Everything around it.** Gapless playback, crossfade, ReplayGain, sleep timer, home screen widget, Android Auto, headset buttons, `.m3u8` import, Last.fm and ListenBrainz.

## Privacy

Furinar talks only to the server you set up, to LRCLIB to find lyrics, to GitHub once a day to check for a new version, and to Last.fm or ListenBrainz if you connect them. Online lyrics and the version check can be turned off. Your server password isn't stored: the phone keeps an encrypted token, left out of backups. It asks for access to audio files and nothing else; for videos, it only sees the folders you choose.

## Requirements

Android 8.0 or newer. In English and Portuguese.

## Building

You need JDK 21 and the Android SDK.

```sh
./gradlew :nucleo:test            # lyrics, colors, server protocol: plain JVM, takes seconds
./gradlew :app:assembleDebug      # the app
```

`nucleo` holds the logic that doesn't need Android, and `app` holds the rest: Kotlin, Jetpack Compose and Media3. The code and its comments are in Portuguese. Without a signing key, `:app:assembleRelease` builds a preview that installs next to the published app. The design document is [`docs/DESENHO.md`](docs/DESENHO.md), also in Portuguese.

## Credits

[BSD 3-Clause license](LICENSE): use, change and share it freely, as long as you keep the credit to the original project. Typeface: [Familjen Grotesk](https://github.com/Familjen/Familjen-Grotesk), SIL Open Font License. The songs, artists and covers in the images are made up.

Inspired by **Furina**, from *Genshin Impact*. This is a fan project, not affiliated with HoYoverse.
