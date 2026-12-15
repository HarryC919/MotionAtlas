#!/usr/bin/env python3
"""Capture authentic live MotionAtlas v1.1.0 screen recordings using a temporary
Android 17 (API 37) arm64 emulator and synthetic GPS coordinates (Kunshan demo
corridor). Cleans up the temporary AVD automatically on exit.

Outputs (696x1527-compatible portrait H.264 MP4s at 60 fps):
  - public/recordings/live_mode_switch.mp4
  - public/recordings/live_recording_flow.mp4
"""

from __future__ import annotations

import os
import shutil
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
PROD_DIR = Path(__file__).resolve().parents[1]
RECORDINGS_DIR = PROD_DIR / "public/recordings"
RECORDINGS_TS = PROD_DIR / "src/config/recordings.ts"
APK_PATH = ROOT / "app/build/outputs/apk/debug/app-debug.apk"

SDK_DIR = Path.home() / "Library/Android/sdk"
ADB = str(SDK_DIR / "platform-tools/adb")
EMULATOR = str(SDK_DIR / "emulator/emulator")
AVD_NAME = "motionatlas_video_capture_tmp"
AVD_ROOT = Path.home() / ".android/avd"
AVD_INI = AVD_ROOT / f"{AVD_NAME}.ini"
AVD_DIR = AVD_ROOT / f"{AVD_NAME}.avd"

SYSIMG_REL = "system-images/android-37.0/google_apis_playstore/arm64-v8a/"


def run(cmd: list[str], check: bool = True, capture: bool = False) -> subprocess.CompletedProcess:
    return subprocess.run(cmd, check=check, text=True, capture_output=capture)


def adb(serial: str, *args: str, check: bool = True, capture: bool = False) -> subprocess.CompletedProcess:
    return run([ADB, "-s", serial, *args], check=check, capture=capture)


def create_temp_avd() -> None:
    AVD_ROOT.mkdir(parents=True, exist_ok=True)
    if AVD_DIR.exists() or AVD_INI.exists():
        raise FileExistsError(AVD_NAME)
    AVD_DIR.mkdir(parents=True, exist_ok=True)

    AVD_INI.write_text(
        f"avd.ini.encoding=UTF-8\n"
        f"path={AVD_DIR}\n"
        f"path.rel=avd/{AVD_NAME}.avd\n"
        f"target=android-37.0\n",
        encoding="utf-8",
    )

    # Temporary portrait profile (1080x2400 @ 420 dpi)
    (AVD_DIR / "config.ini").write_text(
        f"AvdId={AVD_NAME}\n"
        f"PlayStore.enabled=false\n"
        f"abi.type=arm64-v8a\n"
        f"avd.ini.displayname={AVD_NAME}\n"
        f"avd.ini.encoding=UTF-8\n"
        f"disk.dataPartition.size=4096M\n"
        f"fastboot.chosenSnapshotFile=\n"
        f"fastboot.forceChosenSnapshotBoot=no\n"
        f"fastboot.forceColdBoot=yes\n"
        f"fastboot.forceFastBoot=no\n"
        f"hw.accelerometer=yes\n"
        f"hw.arc=false\n"
        f"hw.audioInput=no\n"
        f"hw.battery=yes\n"
        f"hw.camera.back=none\n"
        f"hw.camera.front=none\n"
        f"hw.cpu.arch=arm64\n"
        f"hw.cpu.ncore=4\n"
        f"hw.dPad=no\n"
        f"hw.device.name=pixel_7\n"
        f"hw.gps=yes\n"
        f"hw.gpu.enabled=yes\n"
        f"hw.gpu.mode=auto\n"
        f"hw.initialOrientation=Portrait\n"
        f"hw.keyboard=yes\n"
        f"hw.lcd.density=420\n"
        f"hw.lcd.height=2400\n"
        f"hw.lcd.width=1080\n"
        f"hw.mainKeys=no\n"
        f"hw.ramSize=3072\n"
        f"hw.sdCard=no\n"
        f"hw.sensors.orientation=yes\n"
        f"hw.sensors.proximity=yes\n"
        f"hw.trackBall=no\n"
        f"image.sysdir.1={SYSIMG_REL}\n"
        f"runtime.network.latency=none\n"
        f"runtime.network.speed=full\n"
        f"sdcard.size=512M\n"
        f"showDeviceFrame=no\n"
        f"tag.display=Google Play\n"
        f"tag.id=google_apis_playstore\n"
        f"vm.heapSize=256\n",
        encoding="utf-8",
    )


def cleanup_avd(serial: str | None, proc: subprocess.Popen | None) -> None:
    if serial:
        run([ADB, "-s", serial, "emu", "kill"], check=False)
    if proc and proc.poll() is None:
        try:
            proc.terminate()
            proc.wait(timeout=10)
        except Exception:
            proc.kill()
    if AVD_INI.exists():
        AVD_INI.unlink()
    if AVD_DIR.exists():
        shutil.rmtree(AVD_DIR, ignore_errors=True)


def wait_for_emulator(timeout_sec: int = 120) -> str:
    deadline = time.time() + timeout_sec
    serial = None
    while time.time() < deadline:
        out = run([ADB, "devices"], capture=True).stdout
        for line in out.splitlines():
            if line.startswith("emulator-") and "\tdevice" in line:
                serial = line.split("\t")[0]
                break
        if serial:
            boot = adb(serial, "shell", "getprop", "sys.boot_completed", check=False, capture=True).stdout.strip()
            if boot == "1" and adb(serial, "emu", "avd", "name", capture=True).stdout.splitlines()[0] == AVD_NAME:
                time.sleep(3)
                return serial
        time.sleep(2)
    raise TimeoutError("Timed out waiting for Android 17 emulator to boot")


def enable_clean_demo_status_bar(serial: str) -> None:
    adb(serial, "shell", "settings", "put", "global", "sysui_demo_allowed", "1", check=False)
    adb(serial, "shell", "am", "broadcast", "-a", "com.android.systemui.demo", "-e", "command", "enter", check=False)
    adb(serial, "shell", "am", "broadcast", "-a", "com.android.systemui.demo", "-e", "command", "clock", "-e", "hhmm", "0941", check=False)
    adb(serial, "shell", "am", "broadcast", "-a", "com.android.systemui.demo", "-e", "command", "battery", "-e", "level", "100", "-e", "plugged", "false", check=False)
    adb(serial, "shell", "am", "broadcast", "-a", "com.android.systemui.demo", "-e", "command", "network", "-e", "wifi", "show", "-e", "level", "4", "-e", "mobile", "hide", check=False)
    adb(serial, "shell", "am", "broadcast", "-a", "com.android.systemui.demo", "-e", "command", "notifications", "-e", "visible", "false", check=False)


def send_synthetic_gps_stream(serial: str, count: int, interval_sec: float = 0.65, start_lat: float = 31.3385, start_lon: float = 120.9860) -> None:
    """Stream synthetic Kunshan corridor points moving east-southeast at high-speed rail velocity (~285-302 km/h)."""
    for i in range(count):
        # ~80 m/s -> ~0.00072 deg longitude per second
        lon = start_lon + i * 0.00058
        lat = start_lat - i * 0.00008
        alt = 28.0 + (i % 7) * 0.8
        adb(serial, "emu", "geo", "fix", f"{lon:.6f}", f"{lat:.6f}", f"{alt:.1f}", check=False)
        time.sleep(interval_sec)


def normalize_clip(raw_mp4: Path, out_mp4: Path) -> None:
    """Normalize emulator screenrecord to crisp 60 fps yuv420p H.264 matching app aspect ratio."""
    run(
        [
            "ffmpeg",
            "-y",
            "-v",
            "error",
            "-i",
            str(raw_mp4),
            "-vf",
            "fps=60,scale=720:1600:flags=lanczos",
            "-c:v",
            "libx264",
            "-crf",
            "16",
            "-pix_fmt",
            "yuv420p",
            "-an",
            str(out_mp4),
        ]
    )


def main() -> None:
    if not APK_PATH.exists():
        print(f"Debug APK missing at {APK_PATH}; skipping emulator capture.", file=sys.stderr)
        sys.exit(1)

    RECORDINGS_DIR.mkdir(parents=True, exist_ok=True)
    if "emulator-" in run([ADB, "devices"], capture=True).stdout: raise RuntimeError("Close existing emulators first")
    create_temp_avd()

    serial: str | None = None
    emu_proc: subprocess.Popen | None = None
    try:
        print("Booting temporary Android 17 (API 37) arm64 emulator...")
        emu_proc = subprocess.Popen(
            [
                EMULATOR,
                "-avd",
                AVD_NAME,
                "-no-window",
                "-no-audio",
                "-no-boot-anim",
                "-no-snapshot",
                "-gpu",
                "auto",
            ],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        serial = wait_for_emulator(timeout_sec=140)
        print(f"Emulator booted: {serial}")

        adb(serial, "shell", "cmd", "uimode", "night", "no")
        enable_clean_demo_status_bar(serial)
        adb(serial, "shell", "wm", "dismiss-keyguard", check=False)

        print("Installing MotionAtlas v1.1.0 Debug APK...")
        adb(serial, "install", "-r", "-g", str(APK_PATH))
        for perm in (
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.POST_NOTIFICATIONS",
        ):
            adb(serial, "shell", "pm", "grant", "com.android.motionatlas", perm, check=False)

        # Launch MotionAtlas
        adb(serial, "shell", "am", "start", "-n", "com.android.motionatlas/.MainActivity")
        time.sleep(3.5)

        # Prime initial GPS fix so Live · Gauge shows active signal
        send_synthetic_gps_stream(serial, count=4, interval_sec=0.5)

        # --- Clip 1: Mode switching on Live · Gauge (Road -> Rail -> Air -> Water -> Rail) ---
        print("Recording Clip 1: live_mode_switch.mp4 ...")
        rec1 = subprocess.Popen(
            [ADB, "-s", serial, "shell", "screenrecord", "--size","540x1200","--bit-rate", "4000000", "--time-limit", "10", "/sdcard/clip1.mp4"]
        )
        time.sleep(0.8)
        # Mode tile row sits around y=350 on 1080x2400: Road (~160), Rail (~410), Air (~660), Water (~920)
        for x_tap in (410, 660, 920, 160, 410):
            adb(serial, "shell", "input", "tap", str(x_tap), "355", check=False)
            send_synthetic_gps_stream(serial, count=2, interval_sec=0.6)
            with (RECORDINGS_DIR / f"mode_{x_tap}.png").open("wb") as output:
                subprocess.run([ADB,"-s",serial,"exec-out","screencap","-p"],stdout=output,check=True)
        rec1.wait(timeout=60)
        raw1 = RECORDINGS_DIR / "_raw_clip1.mp4"
        out1 = RECORDINGS_DIR / "live_mode_switch.mp4"
        adb(serial, "pull", "/sdcard/clip1.mp4", str(raw1))
        normalize_clip(raw1, out1)
        raw1.unlink(missing_ok=True)
        print(f"Saved {out1}")

        # --- Clip 2: Live Recording Lifecycle (Start -> Active GPS updates -> Pause) ---
        print("Recording Clip 2: live_recording_flow.mp4 ...")
        rec2 = subprocess.Popen(
            [ADB, "-s", serial, "shell", "screenrecord", "--size","540x1200","--bit-rate", "4000000", "--time-limit", "12", "/sdcard/clip2.mp4"]
        )
        time.sleep(0.8)
        # Center Start (Play) button sits at bottom dock center: x=540, y=2210 on 1080x2400
        adb(serial, "shell", "input", "tap", "540", "2210", check=False)
        send_synthetic_gps_stream(serial, count=11, interval_sec=0.75, start_lon=120.995)
        rec2.wait(timeout=60)
        raw2 = RECORDINGS_DIR / "_raw_clip2.mp4"
        out2 = RECORDINGS_DIR / "live_recording_flow.mp4"
        adb(serial, "pull", "/sdcard/clip2.mp4", str(raw2))
        normalize_clip(raw2, out2)
        raw2.unlink(missing_ok=True)
        print(f"Saved {out2}")

        # Update src/config/recordings.ts so Remotion uses the captured clips
        RECORDINGS_TS.write_text(
            "/** Auto-updated by scripts/capture_emulator_footage.py */\n"
            "export const CAPTURED_RECORDINGS: {\n"
            "  liveModeVideoSrc?: string;\n"
            "  recordingVideoSrc?: string;\n"
            "} = {\n"
            "  liveModeVideoSrc: 'recordings/live_mode_switch.mp4',\n"
            "  recordingVideoSrc: 'recordings/live_recording_flow.mp4',\n"
            "};\n",
            encoding="utf-8",
        )
        print("Updated src/config/recordings.ts with captured emulator videos.")
    finally:
        print("Cleaning up temporary Android 17 emulator...")
        cleanup_avd(serial, emu_proc)


if __name__ == "__main__":
    main()
