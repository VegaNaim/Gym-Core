#!/usr/bin/env python3
"""
Generate smooth looping animated WebP or GIF exercise demonstrations for Gym Core
from start/peak posture image pairs (e.g. RepDB/exercise-dataset downloaded locally
into tools/repdb/ or any 512x512 / 1080x1080 transparent or clean-background pairs).

Usage:
    python scripts/build_exercise_gifs.py --format webp
    python scripts/build_exercise_gifs.py --format gif --source tools/repdb --size 720
    python scripts/build_exercise_gifs.py --validate-only
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import List, Optional, Tuple

try:
    from PIL import Image
except ImportError:
    Image = None  # type: ignore[assignment]


REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_MAP_PATH = REPO_ROOT / "scripts" / "exercise_media_map.json"
DEFAULT_OUTPUT_DIR = REPO_ROOT / "app" / "src" / "main" / "assets" / "exercises_media"
DEFAULT_SOURCE_ROOT = REPO_ROOT / "tools" / "repdb"


def load_canvas_image(path: Path, size: int, bg_rgba: Optional[Tuple[int, int, int, int]]) -> "Image.Image":
    img = Image.open(path).convert("RGBA")
    img.thumbnail((size, size), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (size, size), bg_rgba if bg_rgba is not None else (0, 0, 0, 0))
    offset = ((size - img.width) // 2, (size - img.height) // 2)
    canvas.paste(img, offset, img)
    return canvas


def build_crossfade_frames(
    start_img: "Image.Image",
    peak_img: "Image.Image",
    tween_steps: int = 3,
    hold_ms: int = 550,
    tween_ms: int = 90,
) -> Tuple[List["Image.Image"], List[int]]:
    """
    Create a smooth ping-pong loop:
      start (hold) -> crossfade frames -> peak (hold) -> reverse crossfade frames
    Produces 2 + 2*tween_steps frames (8 frames total when tween_steps=3).
    """
    frames: List["Image.Image"] = [start_img]
    durations: List[int] = [hold_ms]

    for step in range(1, tween_steps + 1):
        alpha = step / float(tween_steps + 1)
        frames.append(Image.blend(start_img, peak_img, alpha))
        durations.append(tween_ms)

    frames.append(peak_img)
    durations.append(hold_ms)

    for step in range(tween_steps, 0, -1):
        alpha = step / float(tween_steps + 1)
        frames.append(Image.blend(start_img, peak_img, alpha))
        durations.append(tween_ms)

    return frames, durations


def save_animation(
    frames: List["Image.Image"],
    durations: List[int],
    out_path: Path,
    fmt: str,
    quality: int,
) -> None:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    if fmt == "webp":
        frames[0].save(
            out_path,
            format="WEBP",
            save_all=True,
            append_images=frames[1:],
            duration=durations,
            loop=0,
            quality=quality,
            method=6,
            lossless=False,
        )
    else:
        rgb_frames = [f.convert("RGB") for f in frames]
        pal_frames = [f.convert("P", palette=Image.Palette.ADAPTIVE, colors=256) for f in rgb_frames]
        pal_frames[0].save(
            out_path,
            format="GIF",
            save_all=True,
            append_images=pal_frames[1:],
            duration=durations,
            loop=0,
            optimize=True,
            disposal=2,
        )


def resolve_pair_paths(source_root: Path, entry: dict) -> Optional[Tuple[Path, Path]]:
    start_rel = str(entry.get("startImage") or "").strip()
    peak_rel = str(entry.get("peakImage") or "").strip()
    if start_rel and peak_rel:
        s = source_root / start_rel if not Path(start_rel).is_absolute() else Path(start_rel)
        p = source_root / peak_rel if not Path(peak_rel).is_absolute() else Path(peak_rel)
        if s.exists() and p.exists():
            return s, p

    # Auto-discovery fallback by <motionType>_0/_1 or <id>_start/_peak
    motion_lower = str(entry.get("motionType") or "").strip().lower()
    ex_id = str(entry.get("id") or "").strip().lower()
    for stem in (motion_lower, ex_id):
        if not stem:
            continue
        for ext in (".png", ".webp", ".jpg", ".jpeg"):
            candidates = [
                (source_root / f"{stem}_start{ext}", source_root / f"{stem}_peak{ext}"),
                (source_root / f"{stem}_0{ext}", source_root / f"{stem}_1{ext}"),
                (source_root / stem / f"0{ext}", source_root / stem / f"1{ext}"),
            ]
            for s, p in candidates:
                if s.exists() and p.exists():
                    return s, p
    return None


def main() -> int:
    parser = argparse.ArgumentParser(description="Build animated WebP/GIF exercise demos for Gym Core.")
    parser.add_argument("--map", type=Path, default=DEFAULT_MAP_PATH, help="Path to exercise_media_map.json")
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE_ROOT, help="Directory with start/peak image pairs")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT_DIR, help="Output directory (assets/exercises_media)")
    parser.add_argument("--format", choices=("webp", "gif"), default="webp", help="Output animation format")
    parser.add_argument("--size", type=int, default=720, help="Square output dimension in px (e.g. 512, 720, 1080)")
    parser.add_argument("--quality", type=int, default=92, help="WebP quality (1-100)")
    parser.add_argument("--tween-steps", type=int, default=3, help="Crossfade frames per direction (3 -> 8 total frames)")
    parser.add_argument("--hold-ms", type=int, default=550, help="Hold duration at start/peak poses (ms)")
    parser.add_argument("--tween-ms", type=int, default=90, help="Duration of each crossfade frame (ms)")
    parser.add_argument("--validate-only", action="store_true", help="Only report existing vs missing exercise media")
    args = parser.parse_args()

    if not args.map.exists():
        print(f"[ERROR] Map file not found: {args.map}", file=sys.stderr)
        return 1

    data = json.loads(args.map.read_text(encoding="utf-8-sig"))
    exercises = data.get("exercises", [])
    existing_lower = {}
    if args.output.exists():
        for f in args.output.iterdir():
            if f.is_file() and f.suffix.lower() in (".webp", ".gif", ".json"):
                existing_lower[f.name.lower()] = f.name

    generated = 0
    missing_pairs: List[str] = []

    if not args.validate_only:
        if Image is None:
            print("[ERROR] Pillow is required to generate WebP/GIF files. Install with: pip install pillow", file=sys.stderr)
            return 2

        bg_rgba = None if args.format == "webp" else (255, 255, 255, 255)
        for entry in exercises:
            motion_type = str(entry.get("motionType") or "").strip()
            ex_id = str(entry.get("id") or "").strip()
            if not motion_type:
                continue
            pair = resolve_pair_paths(args.source, entry)
            if pair is None:
                missing_pairs.append(f"{motion_type} ({ex_id})")
                continue
            start_path, peak_path = pair
            out_name = f"{motion_type.lower()}.{args.format}"
            out_path = args.output / out_name
            start_img = load_canvas_image(start_path, args.size, bg_rgba)
            if start_path.resolve() == peak_path.resolve():
                out_path.parent.mkdir(parents=True, exist_ok=True)
                if args.format == "webp":
                    start_img.save(out_path, format="WEBP", quality=args.quality, method=6, lossless=False)
                else:
                    start_img.convert("RGB").save(out_path, format="GIF", optimize=True)
                existing_lower[out_name.lower()] = out_name
                generated += 1
                print(f"[OK] {out_name} <- {start_path.name} (static/isometric)")
                continue
            peak_img = load_canvas_image(peak_path, args.size, bg_rgba)
            frames, durations = build_crossfade_frames(
                start_img,
                peak_img,
                tween_steps=max(1, args.tween_steps),
                hold_ms=max(100, args.hold_ms),
                tween_ms=max(30, args.tween_ms),
            )
            save_animation(frames, durations, out_path, args.format, args.quality)
            existing_lower[out_name.lower()] = out_name
            generated += 1
            print(f"[OK] {out_name} <- {start_path.name}, {peak_path.name}")

    # Validate final coverage across all 56 exercises
    present: List[str] = []
    missing_final: List[str] = []
    for entry in exercises:
        motion_lower = str(entry.get("motionType") or "").strip().lower()
        ex_id_lower = str(entry.get("id") or "").strip().lower()
        found = None
        for stem in (motion_lower, ex_id_lower):
            for ext in (".webp", ".gif", ".json"):
                if stem and f"{stem}{ext}" in existing_lower:
                    found = existing_lower[f"{stem}{ext}"]
                    break
            if found:
                break
        if found:
            present.append(f"{entry.get('motionType')} -> {found}")
        else:
            missing_final.append(f"{entry.get('motionType')} ({entry.get('nameEs')})")

    print(f"\nResumen: {len(present)}/{len(exercises)} ejercicios con media embebida (generados ahora: {generated}).")
    if missing_final:
        print(f"Faltan {len(missing_final)} ejercicios por mapear/generar:")
        for item in missing_final:
            print(f"  - {item}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
