#!/usr/bin/env python3
"""Extract existing screenshots, diagrams, and branding assets from the
MotionAtlas User Guide (.docx) and Course Poster (.pptx) without modifying
the source documents.
"""

from __future__ import annotations

import hashlib
import json
import struct
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]  # MotionAtlas/
PROD_DIR = Path(__file__).resolve().parents[1]  # docs/demo/video-production/
DOCX_PATH = ROOT / "docs/demo/MotionAtlas_User_Guide.docx"
PPTX_PATH = ROOT / "docs/demo/MotionAtlas_Poster.pptx"

SCREENSHOTS_DIR = PROD_DIR / "public/screenshots"
BRANDING_DIR = PROD_DIR / "public/branding"
DIAGRAMS_DIR = PROD_DIR / "public/diagrams"

# Exact mapping derived from User Guide captions & Poster descriptions.
DOCX_MAP: dict[str, tuple[str, str]] = {
    "word/media/image1.png": ("branding", "app_icon.png"),
    "word/media/image2.png": ("screenshots", "01_live_gauge_light.png"),
    "word/media/image3.png": ("screenshots", "02_live_gauge_dark.png"),
    "word/media/image4.png": ("screenshots", "03_live_view_switcher.png"),
    "word/media/image5.png": ("screenshots", "04_live_data.png"),
    "word/media/image6.png": ("screenshots", "05_live_map_recording.png"),
    "word/media/image7.png": ("screenshots", "06_live_recording_active.png"),
    "word/media/image8.png": ("screenshots", "07_recording_notification.png"),
    "word/media/image9.png": ("screenshots", "08_live_paused.png"),
    "word/media/image10.png": ("screenshots", "09_stop_confirmation.png"),
    "word/media/image11.png": ("screenshots", "10_journey_saved_card.png"),
    "word/media/image12.png": ("screenshots", "11_atlas_route_only.png"),
    "word/media/image13.png": ("screenshots", "12_journeys_list.png"),
    "word/media/image14.png": ("screenshots", "13_journey_detail_top.png"),
    "word/media/image15.png": ("screenshots", "14_journey_detail_charts.png"),
    "word/media/image16.png": ("screenshots", "15_journey_edit_dialog.png"),
    "word/media/image17.png": ("screenshots", "16_journey_detail_export.png"),
    "word/media/image18.png": ("screenshots", "17_statistics_top.png"),
    "word/media/image19.png": ("screenshots", "18_statistics_records_calendar.png"),
    "word/media/image20.png": ("screenshots", "19_statistics_poster_preview.png"),
    "word/media/image21.png": ("screenshots", "20_statistics_calendar_modes.png"),
    "word/media/image22.png": ("screenshots", "21_settings_top.png"),
    "word/media/image23.png": ("screenshots", "22_speed_units.png"),
    "word/media/image24.png": ("screenshots", "23_settings_bottom.png"),
    "word/media/image25.png": ("screenshots", "24_settings_dark.png"),
    "word/media/image26.png": ("diagrams", "user_guide_architecture.png"),
}

PPTX_EXTRA_MAP: dict[str, tuple[str, str]] = {
    "ppt/media/image2.png": ("diagrams", "poster_workflow.png"),
}


def png_dimensions(data: bytes) -> tuple[int, int]:
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        return (0, 0)
    w, h = struct.unpack(">II", data[16:24])
    return (w, h)


def main() -> None:
    for d in (SCREENSHOTS_DIR, BRANDING_DIR, DIAGRAMS_DIR):
        d.mkdir(parents=True, exist_ok=True)

    manifest = []

    def save_entry(zf: zipfile.ZipFile, src_member: str, category: str, dest_name: str, source_doc: str) -> None:
        data = zf.read(src_member)
        target_dir = {"screenshots": SCREENSHOTS_DIR, "branding": BRANDING_DIR, "diagrams": DIAGRAMS_DIR}[category]
        out_path = target_dir / dest_name
        out_path.write_bytes(data)
        w, h = png_dimensions(data)
        sha = hashlib.sha256(data).hexdigest()[:12]
        manifest.append({
            "file": f"public/{category}/{dest_name}",
            "source": f"{source_doc}:{src_member}",
            "width": w,
            "height": h,
            "aspect": round(w / h, 4) if h else None,
            "bytes": len(data),
            "sha256": sha,
        })
        print(f"Extracted {category}/{dest_name:34s} {w:4d}x{h:<4d} ({len(data):7d} B) [{sha}]")

    with zipfile.ZipFile(DOCX_PATH) as zf:
        for member, (cat, name) in DOCX_MAP.items():
            save_entry(zf, member, cat, name, "docs/demo/MotionAtlas_User_Guide.docx")

    with zipfile.ZipFile(PPTX_PATH) as zf:
        for member, (cat, name) in PPTX_EXTRA_MAP.items():
            save_entry(zf, member, cat, name, "docs/demo/MotionAtlas_Poster.pptx")

    manifest_path = PROD_DIR / "public/extracted_manifest.json"
    manifest_path.write_text(json.dumps(manifest, indent=2) + "\n")
    print(f"\nWrote manifest with {len(manifest)} assets -> {manifest_path}")


if __name__ == "__main__":
    main()
