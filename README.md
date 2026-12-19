# Drum Pad

A toddler drum pad for Android: 6 huge pads, four modes (Drums / Synth / Animals / Vehicles); drums, animals and vehicles are bundled recordings
(the synth notes are synthesized in code, and synthesized drums remain as a fallback if a drum clip is missing),
a short sound plays when you switch mode, and there are confetti and ripples on every touch. Plain Java, no Gradle, no AndroidX, no permissions, small APK (~30 KB plus the audio clips).

## Build / install
```
tools/test.sh                      # plain-JVM tests for the sound generators
tools/build.sh                     # -> build/drumpad.apk (needs build-tools 35.0.0 + android-35)
adb install -r build/drumpad.apk
adb shell am start -n com.pemudajawa.drumpadkids/.MainActivity
```

## Keeping a 3-year-old inside the app (screen pinning)
1. Settings > Security (or Security & privacy > More security) > **App pinning** (a.k.a. Screen pinning): turn on.
   Also turn on "Ask for PIN/pattern before unpinning" if you want.
2. Open Drum Pad. Android shows a "Pin this app?" prompt the first time it opens; accept it.
   (If you declined, pin manually: Overview > tap the app icon > Pin.)
3. To **unpin**: touch and hold **Back + Overview** together (gesture navigation: swipe up and hold).
The in-app Back button is ignored on purpose.

Tip: the round button at the top (portrait) or left (landscape) cycles Drums > Synth > Animals > Vehicles (it shows the icon of the next mode: piano keys, paw, car, drum).

## Audio assets
All under `app/src/main/assets` (Ogg Vorbis, mono, 44.1 kHz, peak-normalized to about -3 dBFS):
- `drums/{kick,snare,hat,clap,tom,cymbal}.ogg`: sounds 0-5, replace the synthesized drums when present
- `animals/{dog,cat,cow,duck,sheep,bird}.ogg`: sounds 12-17
- `vehicles/{car,train,firetruck,plane,boat,bike}.ogg`: sounds 18-23
- `fx/switch.ogg`: sound 24, played when the mode button is tapped

Clips are added separately: drop them in, or list sources in a TAB-separated file
(`name<TAB>input<TAB>start_s<TAB>end_s[<TAB>fadeout_s]`, name = path under assets without extension, e.g. `drums/kick`; fadeout_s defaults to 0.12)
and run `tools/encode-clips.sh [list]` (default list `tools/animals.txt`; needs ffmpeg with libvorbis; drums skip the 80 Hz highpass).
Missing/broken clips are silent (animals, vehicles, fx) or fall back to the synthesized sound (drums), never a crash. `tools/build.sh` adds the assets dir automatically when it exists.

Animal sound credits: see app/src/main/assets/animals/CREDITS.txt

## Play Store release

```sh
# once: create the upload key (keep it and its password safe; back it up)
keytool -genkeypair -v -keystore ~/.android/drumpadkids-upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
# each release: bump android:versionCode in AndroidManifest.xml, then
tools/bundle.sh          # -> build/drumpadkids.aab, signed with the upload key (needs: brew install bundletool)
```

The listing text, Play Console form answers, graphics and the privacy policy page are in [docs/store/](docs/store/).

## License
Code: MIT (see LICENSE). The audio clips are excluded; see `app/src/main/assets/animals/CREDITS.txt`.
