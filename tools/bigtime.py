#!/usr/bin/env python3
"""Draws the card with the big time for the outside screen, 128 x 36 pixels.

An app can hand the phone one picture and three short texts per card. So
every minute of the day is a picture of its own, and what stands beside the
time is part of the layout. Usage: bigtime.py <unifont_jp.otf> <res folder>
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont

FONT = ImageFont.truetype(sys.argv[1], 16)
RES = sys.argv[2]
OUT = os.path.join(RES, "drawable-nodpi")
LAYOUTS = os.path.join(RES, "layout")
os.makedirs(OUT, exist_ok=True)
os.makedirs(LAYOUTS, exist_ok=True)

WIDTH, HEIGHT = 128, 36
TIME_W, TIME_H = 56, 28
DIGIT_W, STROKE = 12, 3

# The time is the mouth of the face: what stands left and right of it.
FACES = {
    "sunny": ("☀(´", "`)ﾉ"), "wake": ("ヽ(^", "^)ﾉ"), "coffee": ("(´", "`)☕"),
    "morning": ("(*ﾟ", "ﾟ*)☆"), "love": ("(｡♥", "♥｡)"), "flower": ("(◕", "◕✿)"),
    "joy": ("(≧", "≦)♡"), "smile": ("(*^", "^*)♪"), "cheer": ("٩(◕", "◕)۶"),
    "wink": ("(^", "~)☆"), "bear": ("ʕ•", "•ʔ♡"), "cat": ("=^･", "･^="),
    "blush": ("(⁄⁄", "⁄⁄)"), "hug": ("づ◕", "◕)づ"), "magic": ("(∩^", "^)⊃☆"),
    "star": ("☆(>", "<)☆"), "calm": ("(⌒", "⌒)♪"), "bath": ("(´", "`)♨"),
    "cosy": ("(*´", "`*)♡"), "evening": ("☆(´", "`)☽"), "sleep": ("(-", "-)zZ"),
    "night": ("☾(˘", "˘)☆"), "sleepycat": ("(=˘", "˘=)zZ"), "dream": ("(￣", "￣)zZ"),
}

SPRITES = {
    "flower": ["...###...", "...###...", "####.####", "###...###", ".###.###.", "..#####..", ".###.###.", ".##...##."],
    "blossom": ["..#..", ".#.#.", "#.#.#", ".#.#.", "..#.."],
    "plus": ["..#..", "..#..", "##.##", "..#..", "..#.."],
    "small": [".#.", "###", ".#."],
    "dot": ["#"],
    "ring": [".#.", "#.#", ".#."],
    "star": ["...#...", "...#...", "#######", ".#####.", "..###..", ".##.##.", ".#...#."],
    "heart": [".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."],
    "outline": [".##.##.", "#..#..#", "#.....#", ".#...#.", "..#.#..", "...#..."],
    "tiny": ["#.#", "###", ".#."],
    "moon": ["...####.", "..###...", ".###....", ".###....", ".###....", ".####...", "..####.#", "...####."],
    "cloud": ["...###....", "..#...##..", ".#......#.", "#........#", "##########"],
}

# Strips beside the time: sprite, x, y. The left one is 15 wide, the right 16.
SCENES = {
    "petals": (
        [("plus", 2, 1), ("dot", 11, 3), ("small", 10, 8), ("dot", 1, 11), ("flower", 4, 14), ("dot", 13, 25), ("blossom", 0, 26), ("dot", 8, 29), ("ring", 11, 32)],
        [("dot", 2, 2), ("plus", 9, 2), ("small", 2, 8), ("blossom", 10, 11), ("dot", 5, 15), ("flower", 2, 19), ("dot", 14, 22), ("small", 11, 30), ("dot", 5, 32)],
    ),
    "sparkles": (
        [("star", 6, 1), ("small", 0, 8), ("dot", 12, 11), ("plus", 5, 14), ("dot", 1, 20), ("star", 0, 25), ("small", 10, 24), ("dot", 12, 33)],
        [("plus", 1, 2), ("dot", 12, 4), ("star", 7, 9), ("dot", 2, 14), ("small", 1, 20), ("plus", 9, 22), ("dot", 5, 27), ("small", 3, 31), ("dot", 14, 32)],
    ),
    "hearts": (
        [("outline", 1, 1), ("tiny", 11, 6), ("dot", 5, 10), ("heart", 6, 13), ("dot", 1, 18), ("tiny", 1, 23), ("outline", 7, 25), ("dot", 3, 32)],
        [("tiny", 2, 2), ("heart", 8, 5), ("dot", 3, 9), ("outline", 1, 15), ("dot", 12, 16), ("tiny", 11, 22), ("heart", 3, 27), ("dot", 13, 31)],
    ),
    "moonlight": (
        [("moon", 3, 2), ("dot", 13, 2), ("dot", 1, 13), ("small", 9, 14), ("dot", 4, 19), ("cloud", 2, 24), ("dot", 13, 33)],
        [("dot", 3, 2), ("star", 7, 4), ("small", 1, 10), ("dot", 13, 15), ("plus", 7, 18), ("dot", 2, 21), ("dot", 13, 26), ("cloud", 3, 29)],
    ),
}

WEEKDAYS = {
    "en": ["SU", "MO", "TU", "WE", "TH", "FR", "SA"],
    "fr": ["DI", "LU", "MA", "ME", "JE", "VE", "SA"],
    "ja": ["日", "月", "火", "水", "木", "金", "土"],
}


def canvas(width, height):
    return Image.new("1", (width, height), 0)


def save(image, name):
    image.save(os.path.join(OUT, name + ".png"))


def digit(value):
    """Rounded strokes, tall and narrow; the zero is crossed out."""
    w, h, s = DIGIT_W, TIME_H, STROKE
    big = canvas(w, h)
    d = ImageDraw.Draw(big)
    mid = (h - s) // 2
    if value == "1":
        d.rectangle((w - s - 2, 0, w - 3, h - 1), fill=1)
        d.line((w - s - 2, 0, 1, 6), fill=1)
        d.line((w - s - 2, 1, 1, 7), fill=1)
        d.line((w - s - 2, 2, 1, 8), fill=1)
        return big
    parts = {
        "0": "abcdef", "2": "abged", "3": "abgcd", "4": "fgbc", "5": "afgcd",
        "6": "afgedc", "7": "abc", "8": "abcdefg", "9": "abcdfg",
    }[value]
    boxes = {
        "a": (0, 0, w - 1, s - 1), "d": (0, h - s, w - 1, h - 1),
        "g": (0, mid, w - 1, mid + s - 1),
        "f": (0, 0, s - 1, mid + s - 1), "b": (w - s, 0, w - 1, mid + s - 1),
        "e": (0, mid, s - 1, h - 1), "c": (w - s, mid, w - 1, h - 1),
    }
    for part in parts:
        d.rectangle(boxes[part], fill=1)
    if value == "0":
        d.line((s, h - 8, w - s - 1, 7), fill=1)
        d.line((s, h - 7, w - s - 1, 8), fill=1)
    for x, y in (0, 0), (1, 0), (0, 1):  # Soft corners outside.
        for px, py in (x, y), (w - 1 - x, y), (x, h - 1 - y), (w - 1 - x, h - 1 - y):
            big.putpixel((px, py), 0)
    return big


DIGITS = {c: digit(c) for c in "0123456789"}


def time_picture(hours, minutes):
    image = canvas(TIME_W, TIME_H)
    x = (2 - len(hours)) * (DIGIT_W + 1) // 2
    for c in hours:
        image.paste(DIGITS[c], (x, 0))
        x += DIGIT_W + 1
    x += 1
    for y in 7, 18:
        ImageDraw.Draw(image).rectangle((x, y, x + 1, y + 2), fill=1)
    x += 4
    for c in minutes:
        image.paste(DIGITS[c], (x, 0))
        x += DIGIT_W + 1
    return image


def text_picture(text, limit):
    image = canvas(200, 16)
    ImageDraw.Draw(image).text((8, 0), text, font=FONT, fill=1)
    left, _, right, _ = image.getbbox()
    if right - left > limit:
        sys.exit(f"{text} is too wide: {right - left}")
    return image.crop((left, 0, right, 16))


def strip(items, width):
    image = canvas(width, HEIGHT)
    for name, left, top in items:
        for y, row in enumerate(SPRITES[name]):
            for x, c in enumerate(row):
                if c == "#":
                    if left + x >= width or top + y >= HEIGHT:
                        sys.exit(f"{name} at {left},{top} sticks out")
                    image.putpixel((left + x, top + y), 1)
    return image


def view(kind, x, y, w, h, extra, gravity="start"):
    """One line of text or a picture at a fixed place."""
    if kind == "text":
        return (
            f'    <FrameLayout android:layout_width="{w}px" android:layout_height="{h}px"\n'
            f'        android:layout_marginLeft="{x}px" android:layout_marginTop="{y}px">\n'
            f'        <SubLcdTextView android:id="@android:id/{extra}"\n'
            f'            android:layout_width="wrap_content" android:layout_height="16px"\n'
            f'            android:layout_gravity="{gravity}" android:textColor="#ffffffff"\n'
            f'            android:background="#ff000000" />\n'
            f'    </FrameLayout>\n'
        )
    return (
        f'    <ImageView android:layout_width="{w}px" android:layout_height="{h}px"\n'
        f'        android:layout_marginLeft="{x}px" android:layout_marginTop="{y}px"\n'
        f'        {extra} />\n'
    )


def layout(name, views):
    with open(os.path.join(LAYOUTS, name + ".xml"), "w", encoding="utf-8") as f:
        f.write(
            '<?xml version="1.0" encoding="utf-8"?>\n'
            '<!-- Written by tools/bigtime.py. Drawn by the phone\'s system. -->\n'
            '<FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:layout_width="match_parent" android:layout_height="match_parent"\n'
            '    android:background="#ff000000">\n' + "".join(views) + "</FrameLayout>\n"
        )


def source(name):
    return f'android:src="@drawable/{name}"'


ICON = 'android:id="@android:id/icon"'
SAMPLE = time_picture("18", "08")


def words(image, text, x, y):
    ImageDraw.Draw(image).text((x, y), text, font=FONT, fill=1)


for hour in range(24):
    for minute in range(60):
        save(time_picture(f"{hour:02d}", f"{minute:02d}"), f"o_t_{hour:02d}{minute:02d}")
        if 1 <= hour <= 9:
            save(time_picture(str(hour), f"{minute:02d}"), f"o_t_{hour}{minute:02d}")

TIME_Y = (HEIGHT - TIME_H) // 2
FACE_X = 30  # Where the time starts beside a face or own text.
SCENE_X = 56

for name, (left, right) in FACES.items():
    a, b = text_picture(left, 29), text_picture(right, 39)
    save(a, f"o_l_{name}")
    save(b, f"o_r_{name}")
    ax, bx = max(0, FACE_X - 2 - a.width), FACE_X + TIME_W + 2
    layout(f"o_{name}", [
        view("picture", ax, 2, a.width, 16, source(f"o_l_{name}")),
        view("picture", FACE_X, TIME_Y, TIME_W, TIME_H, ICON),
        view("picture", bx, 2, b.width, 16, source(f"o_r_{name}")),
        view("text", 0, 20, FACE_X - 2, 16, "title", "end"),
        view("text", 88, 20, 40, 16, "text1"),
    ])
    sample = canvas(WIDTH, HEIGHT)
    sample.paste(a, (ax, 2))
    sample.paste(b, (bx, 2))
    sample.paste(SAMPLE, (FACE_X, TIME_Y))
    words(sample, "MO", 12, 20)
    words(sample, "28.12", 88, 20)
    save(sample, f"o_p_{name}")

for name, (left, right) in SCENES.items():
    a, b = strip(left, 15), strip(right, 16)
    save(a, f"o_l_{name}")
    save(b, f"o_r_{name}")
    layout(f"o_{name}", [
        view("picture", 0, 0, 15, HEIGHT, source(f"o_l_{name}")),
        view("text", 15, 2, 39, 16, "title", "end"),
        view("text", 15, 19, 40, 16, "text1", "end"),
        view("picture", SCENE_X, TIME_Y, TIME_W, TIME_H, ICON),
        view("picture", 112, 0, 16, HEIGHT, source(f"o_r_{name}")),
    ])
    sample = canvas(WIDTH, HEIGHT)
    sample.paste(a, (0, 0))
    words(sample, "MO", 38, 2)
    words(sample, "28.12", 15, 19)
    sample.paste(SAMPLE, (SCENE_X, TIME_Y))
    sample.paste(b, (112, 0))
    save(sample, f"o_p_{name}")

for language, names in WEEKDAYS.items():
    for index, name in enumerate(names):
        picture = text_picture(name, 28)
        save(picture, f"o_d_{language}_{index}")
        layout(f"o_own_{language}_{index}", [
            view("text", 0, 2, FACE_X - 2, 16, "title", "end"),
            view("picture", FACE_X, TIME_Y, TIME_W, TIME_H, ICON),
            view("text", 88, 2, 40, 16, "text1"),
            view("picture", FACE_X - 2 - picture.width, 20, picture.width, 16, source(f"o_d_{language}_{index}")),
            view("text", 88, 20, 40, 16, "text2"),
        ])
