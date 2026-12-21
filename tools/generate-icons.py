#!/usr/bin/env python3
"""Generate ikon Muse Multi HP v0.17 (M krem + 3 titik slot, latar plum).

Pure stdlib (tanpa PIL) supaya bisa jalan di CI sebelum Gradle build:
PNG biner tidak ikut snapshot-push, jadi ikon dibuat ulang dari kode
ini setiap build. Desain sama dengan drawable/ic_launcher_foreground.xml.
"""
import math
import pathlib
import struct
import zlib

BG = (0x40, 0x26, 0x32)
M_COLOR = (0xFD, 0xF3, 0xEE)
DOTS = [(392, (0xC9, 0x7B, 0x84)), (512, (0xE8, 0xB4, 0xB8)), (632, (0x8E, 0x9B, 0xC9))]
M_POINTS = [(300, 740), (300, 320), (512, 580), (724, 320), (724, 740)]
M_HALF_WIDTH = 75
DOT_R = 34
DOT_Y = 150


def dist_to_segment(px, py, ax, ay, bx, by):
    dx, dy = bx - ax, by - ay
    length2 = dx * dx + dy * dy
    t = 0 if length2 == 0 else max(0, min(1, ((px - ax) * dx + (py - ay) * dy) / length2))
    cx, cy = ax + t * dx, ay + t * dy
    return math.hypot(px - cx, py - cy)


def pixel(x, y, size, bg=True, round_mask=False, inset=0.0):
    """Warna satu piksel (koordinat desain 1024, supersampling di luar)."""
    if round_mask:
        cx, cy = size / 2, size / 2
        if math.hypot(x - cx, y - cy) > size / 2:
            return (0, 0, 0, 0)
    scale = (1 - 2 * inset) * size / 1024
    off = inset * size
    dx = (x - off) / scale
    dy = (y - off) / scale
    for dot_x, color in DOTS:
        if math.hypot(dx - dot_x, dy - DOT_Y) <= DOT_R:
            return color + (255,)
    for (ax, ay), (bx, by) in zip(M_POINTS, M_POINTS[1:]):
        if dist_to_segment(dx, dy, ax, ay, bx, by) <= M_HALF_WIDTH:
            return M_COLOR + (255,)
    return (BG + (255,)) if bg else (0, 0, 0, 0)


def render(size, bg=True, round_mask=False, inset=0.0):
    ss = 3
    rows = []
    for y in range(size):
        row = bytearray()
        for x in range(size):
            r = g = b = a = 0
            for sy in range(ss):
                for sx in range(ss):
                    pr, pg, pb, pa = pixel(
                        x + (sx + 0.5) / ss, y + (sy + 0.5) / ss,
                        size, bg, round_mask, inset,
                    )
                    r += pr * pa // 255
                    g += pg * pa // 255
                    b += pb * pa // 255
                    a += pa
            n = ss * ss
            if a == 0:
                row += bytes((0, 0, 0, 0))
            else:
                row += bytes((
                    min(255, r * 255 // a), min(255, g * 255 // a),
                    min(255, b * 255 // a), a // n,
                ))
        rows.append(bytes(row))
    return rows


def write_png(path, size, rows):
    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    raw = b"".join(b"\x00" + row for row in rows)
    png = (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(raw, 9))
        + chunk(b"IEND", b"")
    )
    pathlib.Path(path).write_bytes(png)


def main():
    root = pathlib.Path(__file__).resolve().parent.parent
    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for name, size in densities.items():
        base = root / "app/src/main/res" / f"mipmap-{name}"
        base.mkdir(parents=True, exist_ok=True)
        write_png(base / "ic_launcher.png", size, render(size))
        write_png(base / "ic_launcher_round.png", size, render(size, round_mask=True))
        fg = int(size * 2.25)
        write_png(
            base / "ic_launcher_foreground.png", fg,
            render(fg, bg=False, inset=0.16),
        )
        print(name, size, fg)


if __name__ == "__main__":
    main()
