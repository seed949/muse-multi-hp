#!/usr/bin/env python3
"""Generate ikon Multy Seed v0.17.1 dari logo final pilihan Seed.

Maskot biji pink bertunas di bulan sabit rose-gold memegang kunci
(turunan maskot Seed3DS). Sumber: assets/logo-multy-seed.png.b64
(PNG 1024x1024 sebagai teks base64, karena PNG biner tidak bisa ikut
snapshot-push konektor GitHub).

Logika sama dengan tugas Gradle generateLauncherIcons di
app/build.gradle.kts (yang jalan otomatis setiap build/CI); skrip ini
untuk regenerasi manual di lokal. Butuh Pillow.

Komposisi: crop persegi maskot (teks di bawah gambar dibuang),
diskalakan 68% di tengah latar plum #360E31 dengan tepi dibaurkan,
supaya utuh di zona aman adaptive icon bentuk lingkaran/squircle.
"""
import base64
import io
import pathlib

from PIL import Image, ImageDraw, ImageFilter

BG = (0x36, 0x0E, 0x31)
CANVAS = 1024
SCALE = 0.68


def compose(master: Image.Image) -> Image.Image:
    side = int(master.width * 0.815)
    crop = master.crop((int(master.width * 0.0925), 0,
                        int(master.width * 0.0925) + side, side))
    bg = Image.new("RGB", (CANVAS, CANVAS), BG)
    n = int(CANVAS * SCALE)
    fg = crop.resize((n, n), Image.LANCZOS).convert("RGBA")
    alpha = Image.new("L", (n, n), 0)
    px = alpha.load()
    for y in range(n):
        for x in range(n):
            d = max(abs(x - n / 2), abs(y - n / 2)) / (n / 2)
            px[x, y] = 255 if d < 0.78 else max(
                0, int(255 * (1 - (d - 0.78) / 0.22)))
    fg.putalpha(alpha.filter(ImageFilter.GaussianBlur(6)))
    bg.paste(fg, ((CANVAS - n) // 2, (CANVAS - n) // 2), fg)
    return bg


def round_mask(img: Image.Image, size: int) -> Image.Image:
    ss = 4
    im = img.resize((size * ss, size * ss), Image.LANCZOS).convert("RGBA")
    mask = Image.new("L", (size * ss, size * ss), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, size * ss, size * ss), fill=255)
    im.putalpha(mask)
    return im.resize((size, size), Image.LANCZOS)


def main() -> None:
    root = pathlib.Path(__file__).resolve().parent.parent
    raw = base64.b64decode(
        (root / "assets/logo-multy-seed.png.b64").read_text())
    master = Image.open(io.BytesIO(raw)).convert("RGB")
    composed = compose(master)
    view = CANVAS * 72 // 108
    off = (CANVAS - view) // 2
    legacy = composed.crop((off, off, off + view, off + view))
    densities = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0,
                 "xxhdpi": 3.0, "xxxhdpi": 4.0}
    for name, factor in densities.items():
        base = root / "app/src/main/res" / f"mipmap-{name}"
        base.mkdir(parents=True, exist_ok=True)
        size = int(48 * factor)
        legacy.resize((size, size), Image.LANCZOS).save(
            base / "ic_launcher.png")
        round_mask(legacy, size).save(base / "ic_launcher_round.png")
        fg = int(108 * factor)
        composed.resize((fg, fg), Image.LANCZOS).save(
            base / "ic_launcher_foreground.png")
        print(name, size, fg)


if __name__ == "__main__":
    main()
