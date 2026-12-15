#!/usr/bin/env python3
"""Generate temporary local TTS preview audio (or read replacement human voiceover
clips with --sync-only), measure exact clip durations via ffprobe, and emit:
  1. narration/narration.srt
  2. src/config/timing.ts

Matches the seven-scene product-launch narration script in narration/narration.md verbatim.
"""

from __future__ import annotations

import argparse
import json
import math
import shutil
import subprocess
import tempfile
from pathlib import Path

PROD_DIR = Path(__file__).resolve().parents[1]
AUDIO_DIR = PROD_DIR / "public/audio/narration"
SRT_PATH = PROD_DIR / "narration/narration.srt"
TIMING_TS_PATH = PROD_DIR / "src/config/timing.ts"

FPS = 60
TRANSITION_FRAMES = 18  # 0.30 s smooth light-canvas dissolve overlap between scenes

# Seven-scene product-launch clauses matching narration/narration.md verbatim
SCENES = []
for i, section in enumerate((PROD_DIR / "narration/narration.md").read_text().split("## ")[1:], 1):
    title, *lines = section.strip().splitlines()
    SCENES.append(dict(id=f"scene_{i:02}", title=title, clauses=lines,
                       lead_in_sec=.65 if i==1 else .35, tail_out_sec=1.6 if i==7 else .5))


def ffprobe_duration(path: Path) -> float:
    out = subprocess.check_output(
        [
            "ffprobe",
            "-v",
            "error",
            "-show_entries",
            "format=duration",
            "-of",
            "default=noprint_wrappers=1:nokey=1",
            str(path),
        ],
        text=True,
    ).strip()
    return float(out)


def find_audio_file(scene_id: str) -> Path | None:
    for ext in (".wav", ".m4a", ".mp3", ".aac", ".flac"):
        p = AUDIO_DIR / f"{scene_id}{ext}"
        if p.exists():
            return p
    return None


def synthesize_line(scene: dict, voice: str, rate: int) -> Path:
    AUDIO_DIR.mkdir(parents=True, exist_ok=True)
    out_wav = AUDIO_DIR / f"{scene['id']}.wav"
    spoken_text = " ".join(scene["clauses"]).replace("MotionAtlas","Motion Atlas").replace("GPS","G P S")
    tts_text = (
        spoken_text.replace("WGS84", "W G S 84")
        .replace("SQLite", "S Q Lite")
        .replace("GPX", "G P X")
        .replace("CSV", "C S V")
        .replace("FIFO", "F I F O")
        .replace("GNSS", "G N S S")
        .replace("AMap", "A Map")
        .replace("APK", "A P K")
        .replace("MIT", "M I T")
        .replace(" SI ", " S I ")
        .replace("v1.1.0", "version 1.1")
        .replace("T0", "T zero")
        .replace("T1", "T one")
        .replace("T2", "T two")
        .replace("T3", "T three")
    )
    with tempfile.TemporaryDirectory() as tmp:
        staged = Path(tmp) / out_wav.name
        aiff_path = Path(tmp) / f"{scene['id']}.aiff"
        subprocess.run(
            ["say", "-v", voice, "-r", str(rate), "-o", str(aiff_path), tts_text],
            check=True,
        )
        subprocess.run(
            [
                "ffmpeg",
                "-y",
                "-v",
                "error",
                "-i",
                str(aiff_path),
                "-af",
                "silenceremove=start_periods=1:start_silence=0.05:start_threshold=-45dB,areverse,silenceremove=start_periods=1:start_silence=0.05:start_threshold=-45dB,areverse,loudnorm=I=-16:TP=-1.5:LRA=9",
                "-ar",
                "48000",
                "-ac",
                "2",
                "-c:a",
                "pcm_s16le",
                str(staged),
            ],
            check=True,
        )
        if ffprobe_duration(staged) <= 0:
            raise RuntimeError("Empty voice track")
        shutil.copyfile(staged, out_wav)
    return out_wav


def format_srt_time(seconds: float) -> str:
    ms_total = max(0, int(round(seconds * 1000)))
    h = ms_total // 3_600_000
    m = (ms_total % 3_600_000) // 60_000
    s = (ms_total % 60_000) // 1000
    ms = ms_total % 1000
    return f"{h:02d}:{m:02d}:{s:02d},{ms:03d}"


def clause_weight(text: str) -> float:
    words = len(text.split())
    pauses = text.count(",") * 0.4 + text.count("—") * 0.5 + text.count(".") * 0.6 + text.count("?") * 0.6
    return max(2.0, words + pauses)


def slow_preview(audio_file, lengths):
    temp = audio_file.with_suffix(".paced.wav")
    subprocess.run(["ffmpeg","-v","error","-y","-i",str(audio_file),"-af","atempo=0.94",str(temp)],check=True)
    temp.replace(audio_file)
    audio_file.with_suffix(".json").write_text(json.dumps([x/.94 for x in lengths]))


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--sync-only", action="store_true", help="Measure existing audio files without running TTS")
    parser.add_argument("--voice", default="Samantha", help="macOS say voice for temporary preview")
    parser.add_argument("--rate", type=int, default=169, help="Words per minute for temporary TTS preview")
    parser.add_argument("--only", nargs="+", choices=[s["id"] for s in SCENES], help="Synthesize selected scenes and reuse the other audio files")
    args = parser.parse_args()

    scene_timings = []
    subtitle_cues = []
    cursor_frame = 0

    for idx, scene in enumerate(SCENES):
        if args.sync_only or (args.only and scene["id"] not in args.only):
            audio_file = find_audio_file(scene["id"])
            if audio_file is None:
                raise FileNotFoundError(f"Missing narration audio for {scene['id']} in {AUDIO_DIR}")
        else:
            import wave
            audio_file = AUDIO_DIR / (scene["id"] + ".wav")
            lengths = []
            AUDIO_DIR.mkdir(parents=True, exist_ok=True)
            with wave.open(str(audio_file), "wb") as out:
                out.setparams((2,2,48000,0,"NONE",""))
                for line in scene["clauses"]:
                    clip = synthesize_line(dict(id="scratch",clauses=[line]), args.voice, args.rate)
                    with wave.open(str(clip)) as inp:
                        out.writeframes(inp.readframes(inp.getnframes()) + bytes(4*9600))
                        lengths.append(inp.getnframes()/48000 + .2)
                    clip.unlink()
            slow_preview(audio_file, lengths)

        audio_dur = ffprobe_duration(audio_file)
        lead_frames = int(round(scene["lead_in_sec"] * FPS))
        tail_frames = int(round(scene["tail_out_sec"] * FPS))
        audio_frames = int(math.ceil(audio_dur * FPS))
        total_scene_frames = lead_frames + audio_frames + tail_frames

        start_frame = cursor_frame if idx == 0 else cursor_frame - TRANSITION_FRAMES
        audio_start_frame = start_frame + lead_frames
        end_frame = start_frame + total_scene_frames

        scene_timings.append(
            {
                "id": scene["id"],
                "title": scene["title"],
                "audioFile": f"audio/narration/{audio_file.name}",
                "audioDurationSec": round(audio_dur, 3),
                "startFrame": start_frame,
                "durationInFrames": total_scene_frames,
                "audioOffsetInSceneFrames": lead_frames,
            }
        )

        weights = [clause_weight(c) for c in scene["clauses"]]
        if audio_file.with_suffix(".json").exists():
            weights = json.loads(audio_file.with_suffix(".json").read_text())
            assert len(weights)==len(scene["clauses"])
        total_w = sum(weights)
        cue_cursor = audio_start_frame / FPS
        for c_idx, (clause, w) in enumerate(zip(scene["clauses"], weights)):
            seg_dur = audio_dur * (w / total_w)
            c_start = cue_cursor
            c_end = min((audio_start_frame / FPS) + audio_dur + 0.15, cue_cursor + seg_dur)
            if c_idx == len(scene["clauses"]) - 1:
                c_end = (audio_start_frame / FPS) + audio_dur + 0.15
            subtitle_cues.append(
                {
                    "sceneId": scene["id"],
                    "startSec": round(c_start, 3),
                    "endSec": round(c_end, 3),
                    "text": clause,
                }
            )
            cue_cursor += seg_dur

        cursor_frame = end_frame
        print(
            f"{scene['id']} ({scene['title']:29s}): audio={audio_dur:5.2f}s | "
            f"scene={total_scene_frames / FPS:5.2f}s | frames=[{start_frame:5d}..{end_frame:5d}]"
        )

    total_frames = cursor_frame
    total_sec = total_frames / FPS
    print(f"\nTotal video duration: {total_sec:.2f}s ({int(total_sec // 60)}:{total_sec % 60:05.2f}) | {total_frames} frames @ {FPS} fps")

    srt_lines = []
    for i, cue in enumerate(subtitle_cues, start=1):
        srt_lines.append(str(i))
        srt_lines.append(f"{format_srt_time(cue['startSec'])} --> {format_srt_time(cue['endSec'])}")
        srt_lines.append(cue["text"])
        srt_lines.append("")
    SRT_PATH.parent.mkdir(parents=True, exist_ok=True)
    SRT_PATH.write_text("\n".join(srt_lines), encoding="utf-8")
    print(f"Wrote SRT -> {SRT_PATH}")

    ts_content = f"""// AUTO-GENERATED by scripts/generate_tts_and_srt.py — do not hand-edit timings.
// Re-run `npm run sync-timing` after replacing audio clips in public/audio/narration/.

export interface SceneTiming {{
  id: string;
  title: string;
  audioFile: string;
  audioDurationSec: number;
  startFrame: number;
  durationInFrames: number;
  audioOffsetInSceneFrames: number;
}}

export interface SubtitleCue {{
  sceneId: string;
  startSec: number;
  endSec: number;
  text: string;
}}

export const TOTAL_DURATION_IN_FRAMES = {total_frames};
export const TOTAL_DURATION_SEC = {round(total_sec, 3)};

export const SCENE_TIMINGS: Record<string, SceneTiming> = {json.dumps({s['id']: s for s in scene_timings}, indent=2)};

export const SCENE_LIST: SceneTiming[] = {json.dumps(scene_timings, indent=2)};

export const SUBTITLE_CUES: SubtitleCue[] = {json.dumps(subtitle_cues, indent=2)};
"""
    TIMING_TS_PATH.parent.mkdir(parents=True, exist_ok=True)
    TIMING_TS_PATH.write_text(ts_content, encoding="utf-8")
    print(f"Wrote timing config -> {TIMING_TS_PATH}")


if __name__ == "__main__":
    main()
