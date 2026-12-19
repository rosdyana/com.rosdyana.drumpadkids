# Drum Pad design notes

## Sounds: synthesized synth notes and drum fallback + bundled clips (drums, animals, vehicles, switch fx)
`Synth.java` renders 12 mono 44.1 kHz `short[]` at startup (a few ms) with seeded noise so output is deterministic. Real drum clips (`assets/drums/*.ogg`) replace the synthesized drums once decoded; the synthesized drums are the initial sound and the fallback when a clip is missing or fails to decode (MainActivity only calls `setSound` when the decoded clip has length > 1).
0-5 drums (kick, snare, hat, clap, tom, cymbal); 6-11 C-major pentatonic C4 D4 E4 G4 A4 C5 (soft square+triangle from the first odd harmonics, ADSR with 0.6 s release, ~0.9 s). Each sound peaks at 0.70 full scale (-3 dB); the mixer master gain is 0.8. Any combination of pentatonic notes sounds consonant.
`Synth` imports nothing from android.* so `tools/test.sh` runs it on a plain JVM (peaks, kick < 200 Hz, note fundamentals by autocorrelation within 2%, mix/clip helpers).

### Bundled clips: slots 0-5 drums, 12-17 animals, 18-23 vehicles, 24 mode-switch fx (25 slots)
The loader thread decodes in this order: drums (default mode), animals, vehicles, fx/switch. Paths: `drums/{kick,snare,hat,clap,tom,cymbal}`, `animals/{dog,cat,cow,duck,sheep,bird}`, `vehicles/{car,train,firetruck,plane,boat,bike}`, `fx/switch`. Tapping the mode button also triggers slot 24.
Animals are real recordings (CC0 / generated, see history below) in `app/src/main/assets/animals/*.ogg`, produced offline by `tools/encode-clips.sh` (list column 1 is the path under assets without extension; optional 5th column fadeout_s, default 0.12; trim, mono, 44.1 kHz, highpass 80 Hz except for `drums/*` so the kick keeps its low end, fades, peak about -3 dBFS, Vorbis q3). `AssetAudio.decode` copies the asset to `getCacheDir()` (only when missing or size differs), decodes with MediaExtractor + MediaCodec (synchronous loop, API 21 buffers), downmixes, linearly resamples to 44.1 kHz if needed and only ever scales down so peak <= 0.70. Any failure logs a warning and yields a 1-sample silent array. MainActivity decodes on a daemon thread at startup and publishes each clip with `Mixer.setSound`; triggering a not-yet-loaded sound is a no-op. Credits: `app/src/main/assets/animals/CREDITS.txt` (placeholder reference; the file ships with the clips).

## Own AudioTrack mixer instead of SoundPool
SoundPool needs encoded files (WAV bytes) and gives no control over polyphony stealing. `Mixer` keeps one streaming AudioTrack (LOW_LATENCY on API 26+, minimum buffer), writes 256-frame blocks and sums up to 8 voices (oldest stolen when full). `Mixer` takes the whole `short[][]` (Synth + animals) in its constructor and keeps them in an `AtomicReferenceArray` so late-decoded clips can be published safely. The UI thread only writes an int into a 64-slot ring (AtomicInteger index), so triggering never blocks. It writes silence while resumed (lowest latency), and is torn down in onPause / rebuilt in onResume.

## Layout
Four modes (drums, synth, animals, vehicles), each 6 pads; sound index = mode*6 + pad. Portrait 2 cols x 3 rows, landscape 3 x 2; the activity handles rotation itself (configChanges) and PadView re-lays out in onSizeChanged. The mode-switch button lives in its own reserved strip (top center / left side), far from the pads, and cycles 0>1>2>3>0 and shows the icon of the *next* mode (piano keys in drums, paw print in synth, car in animals, drum in vehicles). No text anywhere. Pads trigger only on ACTION_DOWN / ACTION_POINTER_DOWN, so mashing and multitouch work and nothing fires on release or drag.

## Effects (Canvas only)
Pad squash to 0.92 with damped springback and brighten (~150 ms), two expanding ripples, 8-12 confetti circles/stars with gravity fading over 700 ms, plus a floating note glyph in synth mode (a small pink heart in animals mode, a small white cloud puff of three circles in vehicles mode). Colors, backgrounds and shape bases are arrays indexed by mode. Mode change is a 250 ms cross-fade (prevMode, mode, t): pad colors and background lerp, pad shapes cross-fade by alpha when they differ. Animal and vehicle pads show six white Paths each (built once with Path.op for eyes/windows/wheel hubs) with a soft dark outline so they read on the yellow duck pad. Vehicles are side views: car, locomotive, fire truck, airplane, boat, bicycle. Pools are pre-allocated (300 particles, 16 ripples); `postInvalidateOnAnimation` runs only while something is alive.

## Kid-proofing
Immersive sticky fullscreen, keep-screen-on, back ignored, `startLockTask()` once on the first resume (Android shows its own pin prompt; unpin with Back+Overview hold), audio focus requested, volume keys control media. No permissions, no network.

## Animal sound history
- **v1 (2026-12-19), CC0 recordings:** dog = BigSoundBank #2352 (2.62–4.05 s), cat = #1891 (0–1.55), cow = #2384 (0.85–2.45), sheep = #2347 (0.05–0.90), bird = #3503 (0.60–1.55), all by Joseph SARDIN / Le tiroir du fond; duck = Freesound 448208 by florianreichelt (0.75–1.35). All CC0 1.0. Safe for commercial release with no conditions.
- **v2 (current), ElevenLabs Sound Effects:** prompts and trims in `app/src/main/assets/animals/CREDITS.txt`. Generated on the **free** plan. Before a Play Store release, check that plan's licence for commercial use and attribution, and fall back to v1 if needed (re-run `tools/encode-clips.sh` with the v1 trims).

## Drum / vehicle / fx clips (ElevenLabs, 2026-12-19)
All clips were made with eleven_text_to_sound_v2, with the duration set explicitly. Trims are columns 3–5 of the encode-clips list.
- **kick:** "Loud punchy bass drum kick hit from a drum kit, one shot sample", 1 s, trimmed 0–0.30 s.
- **snare:** "A drummer hitting the snare drum hard three times…", first hit only, 0–0.20 s.
- **clap:** "Single hand clap…", 0–0.30 s.
- **tom:** "Loud tom drum hit…", 0–0.40 s.
- **cymbal:** "Single crash cymbal hit…", 0–1.20 s.
- **Hi-hat:** stays synthesized. Three generations of 0.5–1.5 s came back silent (peaks around −45 to −69 dB). Very short one-shot prompts often fail the same way, so use durations of 1 s or more.
- **Vehicles:** car (beep beep, 0–0.8 s), train whistle (0–1.3 s), fire-truck siren (0–1.9 s), propeller plane (0–1.85 s), ship horn (0–1.3 s), bicycle bell (0–0.6 s).
- **fx/switch:** cartoon whoosh, 0–0.35 s.
- **Credits used:** about 21 generations in total for the animals, drums, vehicles and fx.
