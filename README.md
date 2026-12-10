# CloudStream for Windows

A desktop player for the sites you follow. CloudStream loads the same kind of extensions the
Android app uses, so a site shows up here as a provider to browse, search and watch from,
without a browser in the middle.

Extensions arrive in two forms. A repository may publish a desktop build (`.jar`), which is
loaded as it is; otherwise the phone build (`.cs3`) is used, translated into desktop bytecode
the first time it is installed. The Android parts of the framework that an extension expects
are provided by the app, so most extensions run; the ones that lean on something the desktop
does not have yet say so when they fail instead of breaking silently.

## What it does

- Browse every provider's home page, and the genres and years a provider publishes for itself.
- Search one site, or ask every installed provider at once.
- Pick the audio language and the subtitles from the player, shift either of them when a
  release is out of step, and change the speed.
- Look for a subtitle online when a stream arrives without one, or attach a file from your
  own disk.
- Carry on where you stopped: playback position is remembered per title.
- Keep titles in a library, with artwork filled in automatically.
- Download episodes to your disk, hold and resume them, and play them back offline.
- Continue to the next episode on its own when one ends.
- Play a video that is already on your computer.
- Open sites that hide behind a browser check; the page is loaded quietly and the stream is
  fetched with its cookies.
- Back up the library, the watched places and the repositories into a single file, and
  restore it later or on another machine.

## Download

Get the newest build from [Releases](https://github.com/jakariatanjim-svg/cloudstreampc/releases/latest)
(`cloudstreampc-<version>-portable-setup.exe`).

## Installing

1. Run the setup file and choose a folder for the app.
2. Windows may show "Windows protected your PC" because the build is not signed yet. Choose
   **More info**, then **Run anyway**.
3. Open CloudStream from the Start menu. The official repository is already in the list;
   **Extensions** shows everything in it that has a desktop build. Other repositories can be
   added by link or by short code, and the ones whose extensions are phone-only will say so.
   Install the providers you want, and they appear on the Home page.

A Start menu shortcut and an uninstaller are added. During uninstalling you are asked whether
to keep your data folder.

## Requirements

- Windows 10 or 11, 64-bit.
- An internet connection for browsing and streaming.
- About a gigabyte of free space if you plan to keep downloads.

## Where your data lives

Everything stays inside the folder you installed the app into, in `data` next to it: settings,
the library, playback positions, downloaded episodes, the subtitle style, and the browser
engine that challenge pages use. Nothing is written to your user folders, and an update never
touches `data`.

Because it all sits in one place, moving that folder moves the whole app, and taking a copy of
it is a full backup.

## Privacy

There is no account, no telemetry and no tracker. The app talks to the sites your extensions
name, to AniList for poster details, and to GitHub when you ask it to check for a newer
version. Nothing else leaves the computer.

## Licence and credits

CloudStream is free software under the [GNU General Public License v3](LICENSE).

It stands on the work of others: the CloudStream project and its extension authors, mpv and
FFmpeg for playback, Chromium through JCEF for the pages that need a real browser, and
[dex2jar](https://github.com/ThexXTURBOXx/dex2jar) (Apache-2.0) for reading the Dalvik files
that phone extensions are published as. Their licence files travel with the install in the
`mpv` folder and inside the application.
