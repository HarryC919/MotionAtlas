# MotionAtlas video production

[Final 4K video](../MotionAtlas_Demo.mp4) · [Storyboard](storyboard.md) · [Narration](narration/narration.md) · [Subtitles](narration/narration.srt) · [Asset inventory](asset-inventory.md)

Cut 06 is the approved 3840 × 2160, 60 fps video. Git LFS stores the final MP4. See the [demo README](../README.md) for download and checksum instructions. To watch it, no production tools or Android build are required.

## Rebuild from a clean checkout

Run from this directory with Node 24, npm, Python 3.13, uv, FFmpeg and FFprobe. Remotion uses Chromium. The reference environment uses macOS with Helvetica Neue, STIX Two Text and Snell Roundhand. Apple Chancery is the script fallback. Install STIX Two Text before rendering.

Git tracks the edited emulator captures, timing files, source and dependency lockfile. The guide and poster supply the extracted PNGs. The following commands recreate them, synthesize Heart narration and rebuild the score. Back up any replacement voice takes first. The model downloads, generated WAVs, extracted images and render output stay local.

```sh
npm ci
python3 -m pip install numpy pillow
npm run extract-assets
mkdir -p .cache/kokoro
uv venv --python 3.13 .cache/kokoro/.venv
uv pip install --python .cache/kokoro/.venv/bin/python kokoro-onnx==0.6.1
for file in kokoro-v1.0.int8.onnx voices-v1.0.bin; do
  curl -fLsS "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/$file" -o ".cache/kokoro/$file"
done
npm run tts-preview
npm run bgm
npm run typecheck
```

Use `npm run studio` to scrub the 1920 × 1080 composition. To render the optional 720p preview or the native 4K master, use the corresponding command below. Keep the approved file in the parent directory intact. For revisions, update [Prompt.md](Prompt.md) first and increment the output suffix in package.json.

```sh
npm run preview
python3 scripts/check_preview.py output/MotionAtlas_r06_Preview_720p.mp4
npm run render:light
```

Follow the [4K finishing steps](#4k-finishing) after rendering. The QA script checks stream properties and voice offsets and writes cue sheets and transition frames to `output/frames/`.

## Sound and timing

Cut 06 uses Kokoro v1.0 with the American English Heart voice and an original stereo score. Edit [narration.md](narration/narration.md) with one line per cue. The timing generator measures the voice and writes the SRT and `src/config/timing.ts`. Each JSON array supplies line durations in seconds, normalized to the measured chapter length.

For voice comparisons run `.cache/kokoro/.venv/bin/python scripts/neural_voice.py --samples`. The audition files are output/af_heart.wav, output/am_michael.wav and output/bm_george.wav. For a different voice, run the neural script with --voice am_michael instead of --samples, then run npm run sync-timing and npm run bgm. The --only option regenerates a single numbered chapter. Pronunciation hints affect speech only. The legacy macOS voice remains available via npm run tts-system.

### Replacement takes

- For human narration follow narration/recording-guide.md. Replace scene_01.wav through scene_07.wav in public/audio/narration and update their JSON files. Remove a stale JSON to use estimated word weights instead. Run npm run sync-timing and npm run bgm before rendering. Review footage lengths if the read changes substantially.
- Adjust the audio switches, gain, score path and subtitle visibility in src/config/videoConfig.ts. The score generator shapes the ducking envelope. Skip regeneration when supplying a custom premixed bed.
- Adjust scene pauses in scripts/generate_tts_and_srt.py. Keep the 18-frame dissolve consistent with videoConfig. When adding lines, update the matching shots in src/scenes.

## Source assets

See asset-inventory.md and storyboard.md. npm run extract-assets refreshes the PNGs from the neighboring guide and poster. The original documents remain read-only inputs.

Optional recapture requires a local Android SDK, an API 37 ARM emulator image with Google Play, and an existing debug APK at the standard app build path. Close other emulators. Run python3 scripts/capture_emulator_footage.py on macOS. It creates and removes a temporary virtual device, injects synthetic locations, then replaces the demo clips and stills. Check timing, framing, light appearance and notifications before rendering. No physical device is required.

The LiveModes component holds frame zero during the introductory line and starts its source clock on the second Live cue. If replacing the recording or voice, recheck the three selected frames and their word offsets in src/scenes/Story.tsx.

## 4K finishing

For cut 06, complete the BT.709 stream tags after encoding. This lossless remux preserves the image and audio. Verify the tagged file before replacing the untagged export.

```sh
ffmpeg -i output/MotionAtlas_r06_4K.mp4 -c copy -bsf:v h264_metadata=colour_primaries=1:transfer_characteristics=1:matrix_coefficients=1 -color_primaries bt709 -color_trc bt709 -colorspace bt709 -movflags +faststart output/_tagged6.mp4
ffprobe -v error -select_streams v -show_entries stream=color_space,color_transfer,color_primaries,nb_frames,duration output/_tagged6.mp4
mv output/_tagged6.mp4 output/MotionAtlas_r06_4K.mp4
python3 scripts/check_preview.py output/MotionAtlas_r06_4K.mp4
```
