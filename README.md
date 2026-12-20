# PiePlayer: YouTube, but for your own files

PiePlayer is an Android player for the videos and music that are already on your phone. It looks and works like YouTube: the same gestures, the same player, the same small player in the corner. If you know YouTube, you already know PiePlayer. It never uses the internet.

<p align="center">
  <img src="screenshots/home-wide.webp" width="92%" alt="Home screen with a Continue watching row of videos">
</p>

## The idea

Most people already know how to use YouTube without thinking about it. Players for your own files each have their own buttons and gestures to learn. PiePlayer skips that: it takes the YouTube app as its model, so your own videos and music feel the way YouTube does. No account, no ads, no internet.

## What using it is like

When you open PiePlayer, you see your videos and your audio files, grouped by the folders they are in. You can sort them, search by name, and pick up a video you started earlier from a "Continue watching" row.

Tap a video and it plays full screen.

<p align="center">
  <img src="screenshots/player.webp" width="92%" alt="A video playing full screen with the player controls on screen">
</p>

The gestures are the ones you know from YouTube:

- **Double-tap the right or left side** to skip 10 seconds forward or back. Keep tapping for 20, 30 and more.
- **Hold your finger down** to watch at 2x speed, and let go to return to normal.
- **Pinch** to fill the screen, pinch back for the original size.
- **Swipe down** to shrink the video into a small player and keep browsing. Tap it to go back to full screen, or drag it away to close it.
- One extra: **double-tap the middle** to pause or resume without anything appearing on screen.

<p align="center">
  <img src="screenshots/skip.webp" width="46%" alt="Double-tapping the right side skips 10 seconds forward">
  <img src="screenshots/rewind.webp" width="46%" alt="Double-tapping the left side goes 10 seconds back">
</p>
<p align="center">
  <img src="screenshots/hold.webp" width="46%" alt="Holding a finger down plays at 2x speed">
  <img src="screenshots/mini-player-wide.webp" width="46%" alt="A video playing in the small player while browsing a folder">
</p>

The gear button opens the options: playback speed, subtitles, audio language, picture size, screen lock, background play and a floating window (picture-in-picture). Autoplay moves on to the next video when one ends, and Loop repeats the current one. Both are simple on and off switches, and PiePlayer remembers them.

If a video has subtitles or more than one audio language, you can choose between them. A subtitle file sitting next to the video is picked up by itself.

Music keeps playing when the screen is off or when you leave the app, with controls on the lock screen and in the notification.

And when you come back to a file later, it continues from where you stopped.

The common formats all work, including MP4, MKV, AVI, WebM, MOV, MP3, FLAC and Opus.

Everything works the same with the phone held upright.

<p align="center">
  <img src="screenshots/home.webp" width="19%" alt="Home screen with a Continue watching row and the folders of videos">
  <img src="screenshots/mini-player.webp" width="19%" alt="A video playing in the small player while browsing a folder">
  <img src="screenshots/vertical-video.webp" width="19%" alt="An upright video playing full screen with the player controls">
  <img src="screenshots/options.webp" width="19%" alt="The options menu with speed, subtitles, audio track, autoplay and loop">
  <img src="screenshots/music.webp" width="19%" alt="The music player">
</p>

## Install

Download the newest `PiePlayer` file from the [Releases page](https://github.com/re603/pieplayer/releases/latest) and open it on your phone. It needs Android 8 or newer.

## Where it stands

This is version 2.0. Version 1.0, with its own look and its swipe gestures for volume, brightness and seeking, stays available on the [Releases page](https://github.com/re603/pieplayer/releases).

## Credits

PiePlayer plays media with [libVLC](https://www.videolan.org/vlc/libvlc.html) from the VideoLAN project, which is licensed under the LGPL 2.1.

PiePlayer is an independent project. It is not affiliated with or endorsed by YouTube or Google. YouTube is a trademark of Google LLC.

<sub>The videos shown in the screenshots belong to their respective owners and are used here only to show the app.</sub>
