#!/usr/bin/env python3
"""Generates the fictional demo videos of a DEMO PARCEL delivery worker.

Everything is drawn by code: no real person, no real brand.
Usage: python3 generate.py <output-directory>     (needs Pillow and ffmpeg)
"""
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

W, H, FPS, SECONDS = 720, 1280, 24, 6
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

YELLOW, RED, GREEN = (247, 196, 0), (200, 30, 30), (40, 150, 70)
SKIN, TROUSERS, SHOE = (176, 180, 188), (38, 44, 58), (20, 20, 24)  # neutral grey figure

SCENARIOS = {
    # name: polo color, trim color, logo on polo, vehicle, action
    "conforming": dict(polo=YELLOW, trim=RED, logo=True, vehicle="van", action="parcel"),
    "wrong_uniform": dict(polo=GREEN, trim=GREEN, logo=False, vehicle="van", action="parcel"),
    "unlisted_vehicle": dict(polo=YELLOW, trim=RED, logo=True, vehicle="motorcycle", action="parcel"),
    "payment_request": dict(polo=YELLOW, trim=RED, logo=True, vehicle="van", action="terminal"),
}


def font(size):
    return ImageFont.truetype(FONT, int(size))


def background(d, vehicle):
    d.rectangle([0, 0, W, 560], fill=(150, 196, 232))            # sky
    d.rectangle([0, 300, W, 560], fill=(196, 206, 190))          # far hedge
    d.rectangle([0, 560, W, 700], fill=(120, 124, 130))          # road
    d.rectangle([0, 700, W, H], fill=(206, 196, 178))            # pavement
    for x in range(0, W, 120):
        d.line([x, 700, x - 60, H], fill=(190, 180, 162), width=3)
    if vehicle == "van":
        d.rounded_rectangle([330, 330, 700, 590], 26, fill=(250, 250, 250), outline=(90, 90, 90), width=4)
        d.rounded_rectangle([350, 352, 470, 440], 12, fill=(90, 120, 150))       # window
        d.rectangle([486, 470, 690, 482], fill=RED)                               # stripe
        d.text((492, 400), "DEMO", font=font(46), fill=RED)
        d.text((492, 492), "PARCEL", font=font(46), fill=RED)
        for cx in (410, 630):
            d.ellipse([cx - 44, 560, cx + 44, 648], fill=(30, 30, 34))
            d.ellipse([cx - 18, 586, cx + 18, 622], fill=(170, 170, 176))
    else:  # plain, unmarked motorcycle
        for cx in (440, 640):
            d.ellipse([cx - 56, 540, cx + 56, 652], fill=(30, 30, 34))
            d.ellipse([cx - 22, 574, cx + 22, 618], fill=(170, 170, 176))
        d.polygon([(440, 596), (520, 500), (610, 500), (640, 596)], fill=(60, 60, 70))
        d.rounded_rectangle([500, 470, 610, 510], 12, fill=(24, 24, 28))          # seat
        d.line([470, 520, 440, 440], fill=(60, 60, 70), width=10)                  # fork
        d.line([410, 440, 480, 440], fill=(24, 24, 28), width=10)                  # handlebar


def worker(img, cx, feet_y, s, sc, bob):
    """Draws the worker facing the camera. s is the scale, cx the body center."""
    d = ImageDraw.Draw(img)
    polo, trim = sc["polo"], sc["trim"]
    y = feet_y - 760 * s + bob

    def box(x0, y0, x1, y1, **kw):
        d.rectangle([cx + x0 * s, y + y0 * s, cx + x1 * s, y + y1 * s], **kw)

    def rbox(x0, y0, x1, y1, r, **kw):
        d.rounded_rectangle([cx + x0 * s, y + y0 * s, cx + x1 * s, y + y1 * s], r * s, **kw)

    # legs and shoes
    box(-78, 430, -8, 730, fill=TROUSERS)
    box(8, 430, 78, 730, fill=TROUSERS)
    rbox(-92, 720, -4, 760, 14, fill=SHOE)
    rbox(4, 720, 92, 760, 14, fill=SHOE)
    # belt with a handheld scanner clipped on the wearer's right hip (image left)
    box(-100, 420, 100, 446, fill=(24, 24, 28))
    rbox(-112, 430, -66, 520, 8, fill=(54, 58, 66), outline=(10, 10, 10), width=2)
    box(-104, 440, -74, 478, fill=(120, 210, 230))
    # head and neck: a neutral grey mannequin, no facial features
    box(-22, 96, 22, 140, fill=SKIN)
    d.ellipse([cx - 62 * s, y - 20 * s, cx + 62 * s, y + 112 * s], fill=SKIN)
    # polo: body, short sleeves, bare forearms
    rbox(-110, 130, 110, 440, 22, fill=polo, outline=(60, 50, 10), width=2)
    for side in (-1, 1):
        d.polygon([(cx + side * 104 * s, y + 136 * s), (cx + side * 176 * s, y + 190 * s),
                   (cx + side * 150 * s, y + 262 * s), (cx + side * 104 * s, y + 232 * s)],
                  fill=polo, outline=(60, 50, 10))
        d.line([cx + side * 160 * s, y + 222 * s, cx + side * 150 * s, y + 262 * s], fill=trim, width=int(10 * s))
    # collar (two flaps) and button placket
    d.polygon([(cx - 60 * s, y + 126 * s), (cx, y + 190 * s), (cx - 14 * s, y + 126 * s)], fill=trim)
    d.polygon([(cx + 60 * s, y + 126 * s), (cx, y + 190 * s), (cx + 14 * s, y + 126 * s)], fill=trim)
    box(-5, 190, 5, 262, fill=trim)
    for by in (206, 232, 256):
        d.ellipse([cx - 4 * s, y + (by - 4) * s, cx + 4 * s, y + (by + 4) * s], fill=(255, 255, 255))
    # logo on the wearer's left chest, which is the right side of the image
    if sc["logo"]:
        rbox(22, 196, 100, 248, 6, fill=(255, 255, 255), outline=RED, width=max(1, int(3 * s)))
        d.text((cx + 30 * s, y + 200 * s), "DEMO", font=font(19 * s), fill=RED)
        d.text((cx + 26 * s, y + 222 * s), "PARCEL", font=font(17 * s), fill=RED)
    # forearms reaching forward, then what the hands hold
    for side in (-1, 1):
        d.line([cx + side * 156 * s, y + 250 * s, cx + side * 96 * s, y + 356 * s], fill=SKIN, width=int(34 * s))
    if sc["action"] == "parcel":
        box(-112, 316, 112, 430, fill=(190, 140, 84), outline=(120, 84, 44), width=3)
        box(-14, 316, 14, 430, fill=(214, 190, 150))                      # tape
        box(-92, 346, -30, 392, fill=(255, 255, 255))                    # label
        for ly in (356, 368, 380):
            d.line([cx - 84 * s, y + ly * s, cx - 40 * s, y + ly * s], fill=(60, 60, 60), width=2)
    else:  # a card payment terminal held out toward the camera
        rbox(-70, 280, 70, 470, 14, fill=(30, 32, 40), outline=(0, 0, 0), width=3)
        box(-54, 296, 54, 356, fill=(140, 220, 150))
        d.text((cx - 46 * s, y + 302 * s), "PAY", font=font(24 * s), fill=(10, 60, 20))
        d.text((cx - 46 * s, y + 328 * s), "49.00", font=font(22 * s), fill=(10, 60, 20))
        for r in range(4):
            for c in range(3):
                kx, ky = -48 + c * 36, 368 + r * 24
                rbox(kx, ky, kx + 26, ky + 17, 3, fill=(210, 212, 220))
        box(-40, 258, 40, 280, fill=(60, 110, 200))                       # bank card in the slot
    for side in (-1, 1):
        d.ellipse([cx + side * 100 * s - 22 * s, y + 340 * s, cx + side * 100 * s + 22 * s, y + 384 * s], fill=SKIN)


def frame(sc, t):
    """t goes from 0 to 1 over the clip: the worker walks from the vehicle to the door."""
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    background(d, sc["vehicle"])
    walk = min(1.0, t / 0.7)
    ease = walk * walk * (3 - 2 * walk)
    s = 0.62 + 0.38 * ease
    cx = 250 + 80 * ease
    feet_y = 820 + 400 * ease
    bob = 0 if walk >= 1 else 8 * s * abs(((t * SECONDS * 2) % 1) - 0.5)
    worker(img, cx, feet_y, s, sc, bob)
    return img


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("out")
    out.mkdir(parents=True, exist_ok=True)
    total = FPS * SECONDS
    for name, sc in SCENARIOS.items():
        ffmpeg = subprocess.Popen(
            ["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24",
             "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-an", "-c:v", "libx264",
             "-pix_fmt", "yuv420p", "-profile:v", "baseline", "-crf", "24",
             "-movflags", "+faststart", str(out / f"demo_{name}.mp4")],
            stdin=subprocess.PIPE)
        for i in range(total):
            ffmpeg.stdin.write(frame(sc, i / (total - 1)).tobytes())
        ffmpeg.stdin.close()
        ffmpeg.wait()
        frame(sc, 0.9).save(out / f"demo_{name}.png")
        print("wrote", out / f"demo_{name}.mp4")


if __name__ == "__main__":
    main()
