# Harish — Video Editor for Android

A simple, fast video editor for Android. Join videos and photos, trim, split and reorder them, change speed, rotate,
pick a canvas shape, add music and text, apply colour filters, and export in up to 4K.
Built with **Kotlin**, **Jetpack Compose** and **Media3** (ExoPlayer for the preview,
Transformer for the export).

---

## Features

### Clips
- **New project** – pick videos **and photos** with Android's picker (no storage permission needed); they play in the order picked
- **Photos** – each shows for 3 s to start with; **Duration** sets 0.5–15 s. Rotate, flip, canvas, text and filters work on photos too
- **Timeline** – clips and songs on one time scale with a fixed playhead in the middle and a time ruler; scroll to move through the video (the preview follows), pinch with two fingers to zoom
- **Reorder** – long-press a clip on the timeline and drag it before or after another
- **Add** more videos or photos any time (＋ at the end of the video track)
- **Trim** – two handles on the clip; the preview shows the frame you're dragging
- **Split** – cuts the clip at the playhead
- **Speed** – 0.25x to 4x per clip; the sound keeps its normal pitch
- **Rotate** (90° steps) and **Flip** (mirror) per clip
- **Copy**, **Move** left / right, **Delete**
- **Undo** (up to 50 steps)

### Whole video
- **Canvas** – Original · 9:16 · 4:5 · 1:1 · 16:9, with **Fit** (black bars) or **Fill** (crop edges)
- **Music track** – add as many songs as you like, shown as bars above the clips (overlapping songs get their own rows and play together). Tap a song to select it, then:
  - drag its white edges to cut the start or end, long-press and drag it to move it
  - **Edit** (exact start, part of the song, volume, fade) · **Split** at the playhead · **Copy** · **Delete**
- **Volume** – each clip's own sound from 0 to 200% (mute with one tap), shown as 🔊 on the clip; pick clips in a row and **Apply to all**
- **Text** – titles and captions with colour, size, top / centre / bottom, optional dark box, and start / end time
- **Filters** – Vivid · Warm · Cool · B&W · Vintage, plus brightness, contrast and saturation

### Export
- **720p · 1080p · 4K**, **30 or 60 fps**; shows the output size and an estimated file size first
- H.264 (HEVC for 4K, half the size) on the phone's hardware encoder, AAC sound
- Saved to **Movies › Video Editor**, listed on the start screen; Play or Share right after

The preview is live: speed, volume, music and filters play as they will export; canvas, rotation
and texts are drawn on top in the same proportions.

---

## Tech stack

| Area | Library |
|---|---|
| Language | Kotlin 2.4 (AGP 9 built-in Kotlin) |
| UI | Jetpack Compose, Material 3 |
| Preview | Media3 ExoPlayer (+ Media3 effects for live filters) |
| Export | Media3 Transformer, Media3 effects |
| DI | Hilt (KSP) |
| Build | Gradle 9.8, version catalog, minSdk 30, targetSdk 37 |

## Architecture

```
app/src/main/java/com/harish/videoeditor/
├── data/
│   ├── export/       ExportManager (Transformer, saving to Movies), ExportedVideos (list)
│   ├── media/        MediaReader (length, size, rotation), ThumbnailLoader
│   ├── project/      ProjectSession (the open project + Undo)
│   └── settings/     ThemeRepository
├── domain/
│   ├── model/        Project, Clip, Canvas, Music, TextItem, Filter, ExportOptions
│   └── edit/         Timeline: split, trim, move, locate, output size, bitrate (pure Kotlin, tested)
├── editor/           CompositionBuilder (project -> Media3 Composition), PreviewPlayer,
│                     FilterEffects, TextOverlay, VolumeAudioProcessor
└── ui/               home, editor (screen, preview, sheets, text), navigation, theme, brand, splash
```

**How an export works**

```
Project ──CompositionBuilder──▶ Composition ──Transformer──▶ cache file ──▶ Movies/Video Editor
  clips: trim, speed, rotate, fit to canvas      (GPU effects + hardware encoder)
  songs: one track each — silence until its start, then its part, volume, fades
  whole: filter, frame rate, texts
```

## Getting started

Open the folder in Android Studio, let Gradle sync, and run the `app` configuration.

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # debug APK
```

## Continuous integration

| Workflow | Runs on | Does |
|---|---|---|
| `ci.yml` | every branch push / pull request | unit tests + debug APK artifact |
| `release.yml` | a `v*` tag | tests, signed APK + AAB attached to the GitHub Release |

Release signing uses four repository secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## Permissions

None. Videos and songs come from Android's picker, and saving into Movies needs no permission.

## Roadmap ideas
- Blurred or coloured background for Fit
- Transitions between clips
- Voice-over recording
- Stickers and animated text
- Export in the background with a notification

## Author

**Harish** — [github.com/HarishKumarKG](https://github.com/HarishKumarKG)
