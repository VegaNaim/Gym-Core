#!/usr/bin/env python3
"""
Remastered animated WebP/GIF generator for Gym Core (56 exercises).

Key improvements over naive linear crossfading:
1. Background-aware foreground bounding-box detection + unified scale factor +
   locked bottom-anchor (feet / bench / machine base) alignment between `start`
   and `peak` so the athlete and apparatus never zoom or jump mid-rep.
2. Smooth 12-20 frame cosine ease-in-out cycle (default 18 frames: start hold ->
   concentric glide -> peak hold -> eccentric return) with S-curve anti-ghosting
   blending and a unified background color across every frame.
3. Cable / pulley weight-stack motion synthesis: for cable exercises
   (tricep_pushdown, lat_pulldown, seated_cable_row, cable_crossover_fly,
   cable_lateral_raise, face_pull, cable_crunch), detects the static dark weight
   stack column inside the pulley tower and translates its active plates
   vertically in sync with the concentric/eccentric phase so the stack visibly
   rises and lowers on every repetition.

Usage:
    python scripts/build_exercise_gifs.py --format webp --size 720 --frames 18 --quality 90
    python scripts/build_exercise_gifs.py --validate-only
"""

from __future__ import annotations

import argparse
import json
import math
import sys
from pathlib import Path
from typing import List, Optional, Tuple

try:
    from PIL import Image, ImageChops
except ImportError:
    Image = None  # type: ignore[assignment]
    ImageChops = None  # type: ignore[assignment]


REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_MAP_PATH = REPO_ROOT / "scripts" / "exercise_media_map.json"
DEFAULT_OUTPUT_DIR = REPO_ROOT / "app" / "src" / "main" / "assets" / "exercises_media"
DEFAULT_SOURCE_ROOT = REPO_ROOT / "tools" / "repdb"

CABLE_EXERCISES = {
    "tricep_pushdown",
    "lat_pulldown",
    "seated_cable_row",
    "cable_crossover_fly",
    "cable_lateral_raise",
    "face_pull",
    "cable_crunch",
}


def sample_background_rgb(img: "Image.Image") -> Tuple[int, int, int]:
    rgb = img.convert("RGB")
    w, h = rgb.size
    pts = [
        rgb.getpixel((2, 2)),
        rgb.getpixel((max(0, w - 3), 2)),
        rgb.getpixel((2, max(0, h - 3))),
        rgb.getpixel((max(0, w - 3), max(0, h - 3))),
    ]
    r = sorted(p[0] for p in pts)[1]
    g = sorted(p[1] for p in pts)[1]
    b = sorted(p[2] for p in pts)[1]
    return (r, g, b)


def detect_foreground_bbox(img: "Image.Image", bg_rgb: Tuple[int, int, int], threshold: int = 24) -> Tuple[int, int, int, int]:
    w, h = img.size
    if img.mode == "RGBA":
        alpha_bbox = img.getchannel("A").getbbox()
        if alpha_bbox and alpha_bbox != (0, 0, w, h):
            return alpha_bbox

    rgb = img.convert("RGB")
    bg_img = Image.new("RGB", (w, h), bg_rgb)
    diff = ImageChops.difference(rgb, bg_img).convert("L")
    mask = diff.point(lambda px: 255 if px > threshold else 0)
    bbox = mask.getbbox()
    return bbox if bbox is not None else (0, 0, w, h)


def align_pair_to_canvas(
    start_raw: "Image.Image",
    peak_raw: "Image.Image",
    size: int,
) -> Tuple["Image.Image", "Image.Image", Tuple[int, int, int]]:
    """
    Normalizes scale (single shared scale factor -> zero zoom) and locks both
    start and peak to the exact same bottom baseline and horizontal center.
    """
    bg_s = sample_background_rgb(start_raw)
    bg_p = sample_background_rgb(peak_raw)
    unified_bg = (
        (bg_s[0] + bg_p[0]) // 2,
        (bg_s[1] + bg_p[1]) // 2,
        (bg_s[2] + bg_p[2]) // 2,
    )

    s_bbox = detect_foreground_bbox(start_raw, bg_s)
    p_bbox = detect_foreground_bbox(peak_raw, bg_p)

    s_crop = start_raw.convert("RGB").crop(s_bbox)
    p_crop = peak_raw.convert("RGB").crop(p_bbox)

    sw, sh = s_crop.size
    pw, ph = p_crop.size
    max_w = max(1, sw, pw)
    max_h = max(1, sh, ph)

    # Single shared scale factor keeps athlete & equipment proportions identical
    target_span = int(size * 0.88)
    scale = min(target_span / float(max_w), target_span / float(max_h))

    new_sw = max(1, int(round(sw * scale)))
    new_sh = max(1, int(round(sh * scale)))
    new_pw = max(1, int(round(pw * scale)))
    new_ph = max(1, int(round(ph * scale)))

    s_resized = s_crop.resize((new_sw, new_sh), Image.Resampling.LANCZOS)
    p_resized = p_crop.resize((new_pw, new_ph), Image.Resampling.LANCZOS)

    # Anchor bottom edge identically (feet / bench / machine base stay locked)
    baseline_y = int(round(size * 0.94))
    cx = size // 2

    start_canvas = Image.new("RGB", (size, size), unified_bg)
    peak_canvas = Image.new("RGB", (size, size), unified_bg)

    s_x = max(0, min(size - new_sw, cx - new_sw // 2))
    s_y = max(0, min(size - new_sh, baseline_y - new_sh))
    p_x = max(0, min(size - new_pw, cx - new_pw // 2))
    p_y = max(0, min(size - new_ph, baseline_y - new_ph))

    start_canvas.paste(s_resized, (s_x, s_y))
    peak_canvas.paste(p_resized, (p_x, p_y))
    return start_canvas, peak_canvas, unified_bg


def detect_static_weight_stack_region(
    start_img: "Image.Image",
    peak_img: "Image.Image",
) -> Optional[Tuple[int, int, int, int]]:
    """
    For cable/pulley machines, locates a static dark/metallic rectangular weight
    stack in the left or right outer machine tower zone (when the dataset draws
    the stack fixed between start and peak). Returns (x0, y0, x1, y1) or None.
    """
    w, h = start_img.size
    diff_l = ImageChops.difference(start_img, peak_img).convert("L")
    gray_s = start_img.convert("L")

    # Search outer left [4%..34%] and outer right [66%..96%] vertical bands,
    # mid-to-lower height [34%..88%] where pulley weight stacks sit.
    y_min = int(h * 0.34)
    y_max = int(h * 0.88)
    best_region: Optional[Tuple[int, int, int, int]] = None
    best_score = 0

    for x_start_frac, x_end_frac in ((0.04, 0.34), (0.66, 0.96)):
        x_min = int(w * x_start_frac)
        x_max = int(w * x_end_frac)
        # Find dark, static pixels (gray < 95 and diff < 18)
        dark_xs: List[int] = []
        dark_ys: List[int] = []
        step = 3
        for y in range(y_min, y_max, step):
            for x in range(x_min, x_max, step):
                if gray_s.getpixel((x, y)) < 95 and diff_l.getpixel((x, y)) < 18:
                    dark_xs.append(x)
                    dark_ys.append(y)
        if len(dark_xs) < 45:
            continue
        dark_xs.sort()
        dark_ys.sort()
        # Trim outliers (10th to 90th percentile) to lock onto the dense stack core
        n = len(dark_xs)
        rx0 = dark_xs[int(n * 0.10)]
        rx1 = dark_xs[int(n * 0.90)]
        ry0 = dark_ys[int(n * 0.10)]
        ry1 = dark_ys[int(n * 0.90)]
        rw = rx1 - rx0
        rh = ry1 - ry0
        if 18 <= rw <= int(w * 0.16) and 40 <= rh <= int(h * 0.42):
            score = len(dark_xs)
            if score > best_score:
                best_score = score
                best_region = (rx0, ry0, rx1, ry1)

    return best_region


def apply_weight_stack_lift(
    frame: "Image.Image",
    stack_box: Tuple[int, int, int, int],
    phase: float,
    max_lift_px: int,
    bg_rgb: Tuple[int, int, int],
) -> "Image.Image":
    """
    Translates the active upper portion of the detected pulley weight stack
    upward by `round(phase * max_lift_px)` pixels so the plates visibly rise
    and lower with each repetition.
    """
    lift = int(round(phase * max_lift_px))
    if lift <= 0:
        return frame
    x0, y0, x1, y1 = stack_box
    stack_h = y1 - y0
    active_h = max(16, int(stack_h * 0.58))
    active_y1 = y0 + active_h
    dst_y0 = max(0, y0 - lift)
    actual_lift = y0 - dst_y0
    if actual_lift <= 0:
        return frame

    out = frame.copy()
    plate_block = frame.crop((x0, y0, x1, active_y1))
    # Fill vacated gap below lifted plates with subtle tower interior tone
    gap_tone = (
        max(0, bg_rgb[0] - 26),
        max(0, bg_rgb[1] - 22),
        max(0, bg_rgb[2] - 18),
    )
    gap_patch = Image.new("RGB", (x1 - x0, actual_lift), gap_tone)
    out.paste(gap_patch, (x0, active_y1 - actual_lift))
    out.paste(plate_block, (x0, dst_y0))
    return out


def smoothstep(t: float) -> float:
    t = max(0.0, min(1.0, t))
    return t * t * (3.0 - 2.0 * t)


def build_smooth_frames(
    start_img: "Image.Image",
    peak_img: "Image.Image",
    total_frames: int,
    hold_ms: int,
    step_ms: int,
    stack_box: Optional[Tuple[int, int, int, int]],
    bg_rgb: Tuple[int, int, int],
) -> Tuple[List["Image.Image"], List[int]]:
    """
    Generates a smooth 12-20 frame cosine ease-in-out loop with anti-ghosting
    S-curve blending and optional synchronized cable weight-stack translation.
    """
    clamped = max(12, min(20, total_frames))
    hold_each = 2 if clamped <= 14 else 3
    trans_each = max(4, (clamped - 2 * hold_each) // 2)
    max_lift_px = max(12, int(start_img.size[1] * 0.055))

    frames: List["Image.Image"] = []
    durations: List[int] = []

    # 1. Start hold
    for _ in range(hold_each):
        frames.append(start_img)
        durations.append(hold_ms // hold_each)

    # 2. Concentric forward transition (ease-in-out)
    for i in range(1, trans_each + 1):
        linear_t = i / float(trans_each + 1)
        ease_phase = 0.5 - 0.5 * math.cos(linear_t * math.pi)
        # Double smoothstep compresses mid-blend to eliminate muddy ghosting
        blend_alpha = smoothstep(smoothstep(ease_phase))
        fr = Image.blend(start_img, peak_img, blend_alpha)
        if stack_box is not None:
            fr = apply_weight_stack_lift(fr, stack_box, ease_phase, max_lift_px, bg_rgb)
        frames.append(fr)
        durations.append(step_ms)

    # 3. Peak hold
    peak_lifted = (
        apply_weight_stack_lift(peak_img, stack_box, 1.0, max_lift_px, bg_rgb)
        if stack_box is not None
        else peak_img
    )
    for _ in range(hold_each):
        frames.append(peak_lifted)
        durations.append(hold_ms // hold_each)

    # 4. Eccentric return transition (ease-in-out)
    for i in range(trans_each, 0, -1):
        linear_t = i / float(trans_each + 1)
        ease_phase = 0.5 - 0.5 * math.cos(linear_t * math.pi)
        blend_alpha = smoothstep(smoothstep(ease_phase))
        fr = Image.blend(start_img, peak_img, blend_alpha)
        if stack_box is not None:
            fr = apply_weight_stack_lift(fr, stack_box, ease_phase, max_lift_px, bg_rgb)
        frames.append(fr)
        durations.append(step_ms)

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
            method=4,
            lossless=False,
        )
    else:
        pal_frames = [f.convert("P", palette=Image.Palette.ADAPTIVE, colors=256) for f in frames]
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
    parser = argparse.ArgumentParser(description="Build remastered animated WebP/GIF exercise demos for Gym Core.")
    parser.add_argument("--map", type=Path, default=DEFAULT_MAP_PATH, help="Path to exercise_media_map.json")
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE_ROOT, help="Directory with start/peak image pairs")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT_DIR, help="Output directory (assets/exercises_media)")
    parser.add_argument("--format", choices=("webp", "gif"), default="webp", help="Output animation format")
    parser.add_argument("--size", type=int, default=720, help="Square output dimension in px (e.g. 512, 720, 1080)")
    parser.add_argument("--frames", type=int, default=18, help="Target frame count per loop cycle (12-20)")
    parser.add_argument("--quality", type=int, default=90, help="WebP quality (1-100)")
    parser.add_argument("--hold-ms", type=int, default=540, help="Total hold duration at start/peak poses (ms)")
    parser.add_argument("--step-ms", type=int, default=65, help="Duration of each transition frame (ms)")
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
    cable_animated = 0

    if not args.validate_only:
        if Image is None:
            print("[ERROR] Pillow is required. Install with: pip install pillow", file=sys.stderr)
            return 2

        for entry in exercises:
            motion_type = str(entry.get("motionType") or "").strip()
            if not motion_type:
                continue
            motion_lower = motion_type.lower()
            pair = resolve_pair_paths(args.source, entry)
            if pair is None:
                continue

            start_path, peak_path = pair
            out_name = f"{motion_lower}.{args.format}"
            out_path = args.output / out_name

            start_raw = Image.open(start_path)
            if start_path.resolve() == peak_path.resolve():
                aligned_static, _, _ = align_pair_to_canvas(start_raw, start_raw, args.size)
                out_path.parent.mkdir(parents=True, exist_ok=True)
                if args.format == "webp":
                    aligned_static.save(out_path, format="WEBP", quality=args.quality, method=4, lossless=False)
                else:
                    aligned_static.save(out_path, format="GIF", optimize=True)
                existing_lower[out_name.lower()] = out_name
                generated += 1
                print(f"[OK] {out_name} <- {start_path.name} (static/isometric, aligned)")
                continue

            peak_raw = Image.open(peak_path)
            start_aligned, peak_aligned, unified_bg = align_pair_to_canvas(start_raw, peak_raw, args.size)

            stack_box: Optional[Tuple[int, int, int, int]] = None
            if motion_lower in CABLE_EXERCISES:
                stack_box = detect_static_weight_stack_region(start_aligned, peak_aligned)
                if stack_box is not None:
                    cable_animated += 1

            frames, durations = build_smooth_frames(
                start_aligned,
                peak_aligned,
                total_frames=args.frames,
                hold_ms=max(180, args.hold_ms),
                step_ms=max(35, args.step_ms),
                stack_box=stack_box,
                bg_rgb=unified_bg,
            )
            save_animation(frames, durations, out_path, args.format, args.quality)
            existing_lower[out_name.lower()] = out_name
            generated += 1
            extra = f" + weight-stack lift {stack_box}" if stack_box is not None else ""
            print(f"[OK] {out_name} ({len(frames)} frames){extra}")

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

    print(f"\nResumen: {len(present)}/{len(exercises)} ejercicios con media embebida (regenerados: {generated}, poleas con pila animada: {cable_animated}).")
    if missing_final:
        print(f"Faltan {len(missing_final)} ejercicios por mapear/generar:")
        for item in missing_final:
            print(f"  - {item}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
