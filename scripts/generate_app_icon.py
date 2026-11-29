#!/usr/bin/env python3
"""Generate the LocationInfo Android app icon from the bottom-bar vector drawables.

Reads the current GNSS, Wi-Fi, and Cell bottom-bar icons directly from
``app/src/main/res/drawable/ic_nav_{gnss,wifi,cell}.xml``, arranges them in an
equilateral triangle with three harmonious low-saturation colors on a pure white
background, and writes:

1. Adaptive icon vector drawables:
   - ``app/src/main/res/drawable/ic_launcher_background.xml``
   - ``app/src/main/res/drawable/ic_launcher_foreground.xml``
2. Raster mipmap icons (``ic_launcher.webp`` & ``ic_launcher_round.webp``) across
   ``mdpi`` through ``xxxhdpi``.
3. Optional high-resolution PNG icon and multi-mask preview sheet.
"""

from __future__ import annotations

import argparse
import io
import math
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter
import resvg_py

ANDROID_NS = "http://schemas.android.com/apk/res/android"
CANVAS_SIZE = 108.0
VISIBLE_SIZE = 72.0
SAFE_RADIUS = 33.0
CENTER = CANVAS_SIZE / 2.0

# Pure white background
BACKGROUND_COLOR = "#FFFFFF"

# Three harmonious low-saturation (muted Morandi / Nordic) colors with balanced
# perceptual luminance (~L* 52-55) so none overpowers the others on white.
ICON_COLORS = {
    "gnss": "#587A96",  # Muted slate blue (satellite / sky)
    "wifi": "#658F76",  # Muted sage green (local wireless)
    "cell": "#AD6F65",  # Muted dusty terracotta (cellular tower)
}

# Triangle layout parameters on the 108x108 adaptive icon canvas.
# Centered closely on the 66dp safe circle so all three icons share equal
# breathing room from circular, squircle, and rounded-square launcher masks.
TRIANGLE_RADIUS = 16.4
OPTICAL_Y_OFFSET = 0.0

# Uniform base scale factor for the 24x24 source icons, with subtle per-icon
# optical tuning (Wi-Fi has a shorter vertical silhouette than GNSS/Cell).
BASE_SCALE = 1.04
PER_ICON_SCALE = {
    "gnss": 1.00,
    "wifi": 1.02,
    "cell": 0.98,
}
# Minor per-icon optical nudges (in 108dp canvas units) for visual balance.
PER_ICON_NUDGE = {
    "gnss": (0.0, -0.4),
    "wifi": (0.4, 0.4),
    "cell": (-0.4, 0.0),
}

MIPMAP_SIZES = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}


@dataclass(frozen=True)
class SourceIcon:
    key: str
    label: str
    path_data: str
    viewport_width: float
    viewport_height: float
    bbox_center_x: float
    bbox_center_y: float


@dataclass(frozen=True)
class PlacedIcon:
    source: SourceIcon
    color: str
    scale: float
    translate_x: float
    translate_y: float
    target_cx: float
    target_cy: float


def _android_attr(elem: ET.Element, name: str) -> str:
    value = elem.get(f"{{{ANDROID_NS}}}{name}")
    if value is None:
        raise ValueError(f"Missing android:{name} attribute on <{elem.tag}>")
    return value


def _measure_path_bbox(
    path_data: str, vw: float, vh: float, resolution: int = 240
) -> tuple[float, float, float, float]:
    """Render a vector path and return its tight alpha bounding box in viewport units."""
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" '
        f'width="{resolution}" height="{resolution}" viewBox="0 0 {vw} {vh}">'
        f'<path d="{path_data}" fill="#000000"/>'
        f"</svg>"
    )
    png_bytes = resvg_py.svg_to_bytes(svg_string=svg)
    img = Image.open(io.BytesIO(png_bytes)).convert("RGBA")
    bbox = img.getchannel("A").getbbox()
    if bbox is None:
        return (0.0, 0.0, vw, vh)
    x0, y0, x1, y1 = bbox
    return (
        x0 / resolution * vw,
        y0 / resolution * vh,
        x1 / resolution * vw,
        y1 / resolution * vh,
    )


def load_source_icon(drawable_dir: Path, key: str, filename: str, label: str) -> SourceIcon:
    xml_path = drawable_dir / filename
    tree = ET.parse(xml_path)
    root = tree.getroot()
    vw = float(_android_attr(root, "viewportWidth"))
    vh = float(_android_attr(root, "viewportHeight"))

    paths = root.findall("path")
    if not paths:
        raise ValueError(f"No <path> found in {xml_path}")
    # Combine all pathData entries if multiple exist
    path_data = " ".join(_android_attr(p, "pathData") for p in paths)

    x0, y0, x1, y1 = _measure_path_bbox(path_data, vw, vh)
    return SourceIcon(
        key=key,
        label=label,
        path_data=path_data,
        viewport_width=vw,
        viewport_height=vh,
        bbox_center_x=(x0 + x1) / 2.0,
        bbox_center_y=(y0 + y1) / 2.0,
    )


def compute_triangle_layout(
    sources: dict[str, SourceIcon],
    colors: dict[str, str],
    radius: float = TRIANGLE_RADIUS,
    y_offset: float = OPTICAL_Y_OFFSET,
    base_scale: float = BASE_SCALE,
) -> list[PlacedIcon]:
    """Place GNSS (top), Wi-Fi (bottom-left), and Cell (bottom-right) on an equilateral triangle."""
    cx = CENTER
    cy = CENTER + y_offset

    # Angles in SVG/Android screen coordinates (Y points down):
    # -90 deg = top, 150 deg = bottom-left, 30 deg = bottom-right
    vertices = {
        "gnss": math.radians(-90),
        "wifi": math.radians(150),
        "cell": math.radians(30),
    }

    placed: list[PlacedIcon] = []
    for key in ("gnss", "wifi", "cell"):
        src = sources[key]
        angle = vertices[key]
        nudge_x, nudge_y = PER_ICON_NUDGE[key]
        target_cx = cx + radius * math.cos(angle) + nudge_x
        target_cy = cy + radius * math.sin(angle) + nudge_y
        scale = base_scale * PER_ICON_SCALE[key]

        # With pivot=(0, 0): x' = x * scale + translate_x
        tx = target_cx - src.bbox_center_x * scale
        ty = target_cy - src.bbox_center_y * scale

        placed.append(
            PlacedIcon(
                source=src,
                color=colors[key],
                scale=scale,
                translate_x=tx,
                translate_y=ty,
                target_cx=target_cx,
                target_cy=target_cy,
            )
        )
    return placed


def build_background_vector_xml(bg_color: str = BACKGROUND_COLOR) -> str:
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="108dp"\n'
        '    android:height="108dp"\n'
        '    android:viewportWidth="108"\n'
        '    android:viewportHeight="108">\n'
        "    <path\n"
        f'        android:fillColor="{bg_color}"\n'
        '        android:pathData="M0,0h108v108h-108z" />\n'
        "</vector>\n"
    )


def build_foreground_vector_xml(placed_icons: list[PlacedIcon]) -> str:
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        '    android:width="108dp"',
        '    android:height="108dp"',
        '    android:viewportWidth="108"',
        '    android:viewportHeight="108">',
    ]
    for item in placed_icons:
        lines.extend(
            [
                f"    <!-- {item.source.label} -->",
                "    <group",
                f'        android:name="{item.source.key}"',
                f'        android:scaleX="{item.scale:.4f}"',
                f'        android:scaleY="{item.scale:.4f}"',
                f'        android:translateX="{item.translate_x:.4f}"',
                f'        android:translateY="{item.translate_y:.4f}">',
                "        <path",
                f'            android:fillColor="{item.color}"',
                f'            android:pathData="{item.source.path_data}" />',
                "    </group>",
            ]
        )
    lines.append("</vector>\n")
    return "\n".join(lines)


def build_composite_svg(
    placed_icons: list[PlacedIcon],
    size_px: int,
    include_background: bool = True,
    bg_color: str = BACKGROUND_COLOR,
    crop_to_visible: bool = False,
) -> str:
    """Build an SVG matching the exact Android adaptive icon geometry."""
    if crop_to_visible:
        margin = (CANVAS_SIZE - VISIBLE_SIZE) / 2.0  # 18.0
        viewbox = f"{margin:.4f} {margin:.4f} {VISIBLE_SIZE:.4f} {VISIBLE_SIZE:.4f}"
    else:
        viewbox = f"0 0 {CANVAS_SIZE:.4f} {CANVAS_SIZE:.4f}"

    parts = [
        f'<svg xmlns="http://www.w3.org/2000/svg" '
        f'width="{size_px}" height="{size_px}" viewBox="{viewbox}">',
    ]
    if include_background:
        parts.append(f'  <rect x="0" y="0" width="108" height="108" fill="{bg_color}"/>')
    for item in placed_icons:
        parts.append(
            f'  <g transform="translate({item.translate_x:.4f} {item.translate_y:.4f}) '
            f'scale({item.scale:.4f} {item.scale:.4f})">'
            f'<path d="{item.source.path_data}" fill="{item.color}"/></g>'
        )
    parts.append("</svg>")
    return "\n".join(parts)


def render_svg(svg_str: str) -> Image.Image:
    png_bytes = resvg_py.svg_to_bytes(svg_string=svg_str)
    return Image.open(io.BytesIO(png_bytes)).convert("RGBA")


def measure_safe_zone_usage(placed_icons: list[PlacedIcon]) -> tuple[float, tuple[float, float]]:
    """Return max pixel radial distance from (54, 54) and optical centroid in canvas units."""
    res = 432  # 4 px per canvas unit
    fg = render_svg(build_composite_svg(placed_icons, size_px=res, include_background=False))
    alpha = fg.getchannel("A")
    pixels = alpha.load()
    max_r = 0.0
    sum_x = 0.0
    sum_y = 0.0
    total_w = 0.0
    for y in range(res):
        cy_u = (y + 0.5) / res * CANVAS_SIZE
        dy = cy_u - CENTER
        for x in range(res):
            a = pixels[x, y]
            if a > 16:
                cx_u = (x + 0.5) / res * CANVAS_SIZE
                dx = cx_u - CENTER
                r = math.hypot(dx, dy)
                if r > max_r:
                    max_r = r
                w = a / 255.0
                sum_x += cx_u * w
                sum_y += cy_u * w
                total_w += w
    centroid = (sum_x / total_w, sum_y / total_w) if total_w > 0 else (CENTER, CENTER)
    return max_r, centroid


def _create_mask(size: int, shape: str) -> Image.Image:
    """Create a high-res supersampled anti-aliased alpha mask."""
    ss = 4
    big = size * ss
    mask = Image.new("L", (big, big), 0)
    draw = ImageDraw.Draw(mask)
    if shape == "circle":
        draw.ellipse((0, 0, big - 1, big - 1), fill=255)
    elif shape == "rounded":
        radius = int(big * 0.22)
        draw.rounded_rectangle((0, 0, big - 1, big - 1), radius=radius, fill=255)
    elif shape == "squircle":
        # Superellipse |x|^n + |y|^n <= r^n with n = 4.2
        half = (big - 1) / 2.0
        n = 4.2
        pts = []
        steps = 256
        for i in range(steps):
            theta = 2.0 * math.pi * i / steps
            ct = math.cos(theta)
            st = math.sin(theta)
            x = half + half * math.copysign(abs(ct) ** (2.0 / n), ct)
            y = half + half * math.copysign(abs(st) ** (2.0 / n), st)
            pts.append((x, y))
        draw.polygon(pts, fill=255)
    else:
        raise ValueError(f"Unsupported mask shape: {shape}")
    return mask.resize((size, size), Image.Resampling.LANCZOS)


def render_masked_icon(
    placed_icons: list[PlacedIcon],
    size: int,
    shape: str,
    add_legacy_border: bool = False,
) -> Image.Image:
    """Render the 72x72 visible portion of the adaptive icon inside a launcher mask."""
    base = render_svg(
        build_composite_svg(
            placed_icons, size_px=size, include_background=True, crop_to_visible=True
        )
    )
    mask = _create_mask(size, shape)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.paste(base, (0, 0), mask)

    if add_legacy_border:
        # Subtle hairline border flush with the mask edge so a white icon stays crisp on light wallpapers
        ss = 4
        big = size * ss
        ov_big = Image.new("RGBA", (big, big), (0, 0, 0, 0))
        d = ImageDraw.Draw(ov_big)
        stroke = max(4, int(big * 0.016))
        border_rgba = (210, 216, 222, 160)
        if shape == "circle":
            d.ellipse((0, 0, big - 1, big - 1), outline=border_rgba, width=stroke)
        elif shape == "rounded":
            radius = int(big * 0.22)
            d.rounded_rectangle(
                (0, 0, big - 1, big - 1),
                radius=radius,
                outline=border_rgba,
                width=stroke,
            )
        border_overlay = ov_big.resize((size, size), Image.Resampling.LANCZOS)
        # Clip overlay cleanly to the icon mask
        clipped_overlay = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        clipped_overlay.paste(border_overlay, (0, 0), mask)
        out = Image.alpha_composite(out, clipped_overlay)

    return out


def generate_preview_sheet(placed_icons: list[PlacedIcon], output_path: Path) -> None:
    """Render a visual inspection sheet showing full canvas, safe-zone, masks, and small size."""
    w, h = 1120, 420
    sheet = Image.new("RGBA", (w, h), (236, 240, 244, 255))
    draw = ImageDraw.Draw(sheet)

    def paste_with_shadow(tile: Image.Image, x: int, y: int) -> None:
        pad = 20
        sh = Image.new("RGBA", (tile.width + pad * 2, tile.height + pad * 2), (0, 0, 0, 0))
        alpha = tile.getchannel("A")
        shadow_fill = Image.new("RGBA", tile.size, (15, 23, 42, 42))
        sh.paste(shadow_fill, (pad, pad + 5), alpha)
        sh = sh.filter(ImageFilter.GaussianBlur(8))
        sheet.alpha_composite(sh, (x - pad, y - pad))
        sheet.alpha_composite(tile, (x, y))

    # 1. Full 108dp canvas with 72dp visible box and 66dp safe circle guides
    full_size = 240
    full_img = render_svg(
        build_composite_svg(placed_icons, size_px=full_size, include_background=True, crop_to_visible=False)
    )
    guide = ImageDraw.Draw(full_img)
    scale_px = full_size / CANVAS_SIZE
    v0 = 18 * scale_px
    v1 = 90 * scale_px
    guide.rectangle((v0, v0, v1, v1), outline=(180, 190, 200, 220), width=1)
    s0 = (CENTER - SAFE_RADIUS) * scale_px
    s1 = (CENTER + SAFE_RADIUS) * scale_px
    guide.ellipse((s0, s0, s1, s1), outline=(220, 120, 120, 200), width=1)
    paste_with_shadow(full_img, 40, 75)
    draw.text((40, 335), "108dp Canvas (red: 66dp safe)", fill=(50, 60, 70, 255))

    # 2. Squircle mask (typical Android launcher)
    sq_img = render_masked_icon(placed_icons, 216, "squircle")
    paste_with_shadow(sq_img, 330, 87)
    draw.text((378, 335), "Squircle Mask", fill=(50, 60, 70, 255))

    # 3. Circle mask (Pixel launcher)
    ci_img = render_masked_icon(placed_icons, 216, "circle")
    paste_with_shadow(ci_img, 595, 87)
    draw.text((655, 335), "Circle Mask", fill=(50, 60, 70, 255))

    # 4. Rounded square + small 48dp preview on light & dark cards
    rs_img = render_masked_icon(placed_icons, 144, "rounded")
    paste_with_shadow(rs_img, 880, 65)
    draw.text((898, 222), "Rounded Square", fill=(50, 60, 70, 255))

    # Dark strip for small launcher-size preview
    draw.rounded_rectangle((860, 258, 1060, 355), radius=14, fill=(28, 32, 38, 255))
    small_sq = render_masked_icon(placed_icons, 56, "squircle")
    small_ci = render_masked_icon(placed_icons, 56, "circle")
    sheet.alpha_composite(small_sq, (892, 278))
    sheet.alpha_composite(small_ci, (972, 278))
    draw.text((892, 368), "Small (dark wallpaper)", fill=(50, 60, 70, 255))

    # Header with color swatches
    draw.text((40, 24), "LocationInfo App Icon Preview", fill=(30, 41, 59, 255))
    sx = 330
    for item in placed_icons:
        draw.rounded_rectangle((sx, 22, sx + 18, 40), radius=4, fill=item.color)
        draw.text((sx + 25, 24), f"{item.source.label}: {item.color}", fill=(60, 72, 84, 255))
        sx += 190

    output_path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(output_path)


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate LocationInfo Android launcher icons.")
    parser.add_argument(
        "--project-root",
        type=Path,
        default=Path(__file__).resolve().parent.parent,
        help="Path to the Android project root (default: parent of scripts/).",
    )
    parser.add_argument(
        "--preview",
        type=Path,
        default=None,
        help="Optional path to save a multi-mask PNG preview sheet.",
    )
    parser.add_argument(
        "--export-png",
        type=Path,
        default=None,
        help="Optional path to export a 512x512 Play Store / high-res PNG icon.",
    )
    parser.add_argument(
        "--preview-only",
        action="store_true",
        help="Only render preview/export outputs without modifying app/src/main/res.",
    )
    parser.add_argument("--gnss-color", default=ICON_COLORS["gnss"], help="Hex color for GNSS icon.")
    parser.add_argument("--wifi-color", default=ICON_COLORS["wifi"], help="Hex color for Wi-Fi icon.")
    parser.add_argument("--cell-color", default=ICON_COLORS["cell"], help="Hex color for Cell icon.")
    parser.add_argument("--bg-color", default=BACKGROUND_COLOR, help="Hex background color.")
    args = parser.parse_args()

    res_dir = args.project_root / "app" / "src" / "main" / "res"
    drawable_dir = res_dir / "drawable"

    sources = {
        "gnss": load_source_icon(drawable_dir, "gnss", "ic_nav_gnss.xml", "GNSS"),
        "wifi": load_source_icon(drawable_dir, "wifi", "ic_nav_wifi.xml", "Wi-Fi"),
        "cell": load_source_icon(drawable_dir, "cell", "ic_nav_cell.xml", "Cell"),
    }
    colors = {
        "gnss": args.gnss_color,
        "wifi": args.wifi_color,
        "cell": args.cell_color,
    }

    placed = compute_triangle_layout(sources, colors)
    max_r, (cx, cy) = measure_safe_zone_usage(placed)
    print(f"Safe-zone max radius: {max_r:.2f} / {SAFE_RADIUS:.2f} dp")
    print(f"Visual centroid:      ({cx:.2f}, {cy:.2f}) vs center ({CENTER:.2f}, {CENTER:.2f})")
    if max_r > SAFE_RADIUS:
        print("WARNING: Foreground extends beyond the 66dp adaptive icon safe zone!")

    if not args.preview_only:
        # 1. Write adaptive icon vector drawables
        bg_path = drawable_dir / "ic_launcher_background.xml"
        fg_path = drawable_dir / "ic_launcher_foreground.xml"
        bg_path.write_text(build_background_vector_xml(args.bg_color), encoding="utf-8", newline="\n")
        fg_path.write_text(build_foreground_vector_xml(placed), encoding="utf-8", newline="\n")
        print(f"Wrote {bg_path}")
        print(f"Wrote {fg_path}")

        # 2. Write mipmap raster fallbacks (WebP)
        for folder, size in MIPMAP_SIZES.items():
            mipmap_dir = res_dir / folder
            mipmap_dir.mkdir(parents=True, exist_ok=True)

            sq_icon = render_masked_icon(placed, size, shape="rounded", add_legacy_border=True)
            sq_path = mipmap_dir / "ic_launcher.webp"
            sq_icon.save(sq_path, format="WEBP", lossless=True)

            round_icon = render_masked_icon(placed, size, shape="circle", add_legacy_border=True)
            round_path = mipmap_dir / "ic_launcher_round.webp"
            round_icon.save(round_path, format="WEBP", lossless=True)
            print(f"Wrote {folder}: {size}x{size} webp")

    # 3. Optional high-res 512x512 PNG
    if args.export_png is not None:
        args.export_png.parent.mkdir(parents=True, exist_ok=True)
        hi_res = render_svg(
            build_composite_svg(
                placed,
                size_px=512,
                include_background=True,
                bg_color=args.bg_color,
                crop_to_visible=True,
            )
        )
        hi_res.save(args.export_png)
        print(f"Wrote high-res PNG: {args.export_png}")

    # 4. Optional preview sheet
    if args.preview is not None:
        generate_preview_sheet(placed, args.preview)
        print(f"Wrote preview sheet: {args.preview}")


if __name__ == "__main__":
    main()
