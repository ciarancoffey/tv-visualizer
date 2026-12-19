# TV Visualizer

Milkdrop-style visuals (projectM 4.1.8 + the Cream of the Crop preset pack) for Android TV,
driven by whatever is playing on the device, e.g. the Spotify TV app on an NVIDIA Shield.

Audio comes from Android's AudioPlaybackCapture API (Spotify TV allows capture), so the app needs
`RECORD_AUDIO` plus a MediaProjection token. OLED-friendly: no permanent UI, labels fade in at
random positions and disappear.

![Milkdrop preset reacting to Spotify on the Shield](docs/screenshots/circuit.webp)

| | |
|---|---|
| ![](docs/screenshots/tunnel.webp) | ![](docs/screenshots/rings.webp) |
| ![Preset name fades in at a random spot](docs/screenshots/preset-label.webp) | ![The first capture spike: raw spectrum from Spotify](docs/screenshots/capture-spike.webp) |

## Install
Grab `tv-visualizer-*.apk` from [Releases](../../releases) and sideload it:
```sh
adb connect <shield-ip>:5555
adb install tv-visualizer-*.apk
```
Then run the one-time setup below.

## Remote
| Button | Action |
|---|---|
| ◀ / ▶ | previous / next preset |
| OK | lock / unlock current preset |
| ▲ | show current preset name |
| ▼ or Menu | open the preset browser |
| Back | close menu / exit |

By default every preset shuffles, changing every 30 s with a 4 s blend.

### Preset browser
Browse the Cream of the Crop folders: **Category → Style → Preset** (e.g. Waveform → Spectrum → …).
- **Shuffle …** at the top of each level shuffles only that category or style.
- **Picking a preset** plays and locks it. ◀ / ▶ then step through that style in order. The menu stays
  open so you can preview presets one after another.
- In the menu: ▲▼ move, OK / ▶ select, ◀ / Back go up a level. It closes itself after 20 s idle.
- The choice is remembered between launches.

## Build
Needs JDK 17, Android SDK with NDK 29.0.14206865 and CMake 3.31.6 (`local.properties` → `sdk.dir`).

```sh
git submodule update --init --recursive --depth 1   # projectM v4.1.8 + preset packs
./scripts/make-presets.sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew installDebug
```

## How it works
- `CaptureService` holds a MediaProjection and reads 48 kHz float stereo via `AudioPlaybackCaptureConfiguration`
  (USAGE_MEDIA/GAME/UNKNOWN). The global `Visualizer(0)` doesn't work on the Shield because Spotify plays to
  an `AUDIO_DEVICE_OUT_BUS` output, not the primary mix.
- PCM is queued in native code and handed to projectM on the GL thread (`app/src/main/cpp/tvviz.cpp`).
- projectM is built from source as a static library with `-O3` (without it the CPU-side expression
  evaluator caps the Shield at ~22 fps; with it, 50–60 fps at 1080p).

## License
This app's own code is MIT licensed (see [LICENSE](LICENSE)). The bundled third-party components keep
their own licenses:

## Third-party licenses
- **projectM** ([third_party/projectm](third_party/projectm)): LGPL-2.1. It's linked statically. The full source
  and build scripts for this app are in this repo, so you can rebuild it against a modified projectM.
- **Cream of the Crop presets**: most Milkdrop presets were released without a license. The projectM team
  treats them as effectively public domain and removes presets on request; see the pack's
  [LICENSE.md](https://github.com/projectM-visualizer/presets-cream-of-the-crop/blob/master/LICENSE.md).
- **Milkdrop texture pack**: the textures shipped with Milkdrop plus ones that common presets use. The
  pack recommends bundling it in apps that ship presets.

## First-time device setup
Skip the screen-capture consent prompt and pre-grant audio:
```sh
adb shell appops set ie.ccoffey.tvviz PROJECT_MEDIA allow
adb shell pm grant ie.ccoffey.tvviz android.permission.RECORD_AUDIO
```
The first launch after each install unpacks ~9.8k presets (~10s).
