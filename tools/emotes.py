#!/usr/bin/env python3
"""Draws the emotes for the outside screen: white, 16 pixels high, no grey.

The outside screen's own font lacks many of these characters, so they are
shipped as pictures. Usage: emotes.py <unifont_jp.otf> <res folder>
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont

EMOTES = {
    "sunny": "☀(´▽`)ﾉ", "wake": "ヽ(*^▽^*)ﾉ", "coffee": "(´ω`)っ☕", "morning": "(*ﾟ▽ﾟ*)☆",
    "love": "(｡♥‿♥｡)", "flower": "(◕‿◕✿)", "joy": "(≧◡≦)♡", "smile": "(*^ω^*)♪",
    "cheer": "٩(◕‿◕)۶", "wink": "(^_~)☆", "bear": "ʕ•ᴥ•ʔ♡", "cat": "(=^･ω･^=)",
    "blush": "(⁄⁄>ω<⁄⁄)", "hug": "(づ◕‿◕)づ", "magic": "(∩^o^)⊃━☆", "star": "☆(>ω<)☆",
    "calm": "(⌒‿⌒)♪", "bath": "(´▽`)♨", "cosy": "(*´ω`*)♡", "evening": "☆(´∀`)☽",
    "sleep": "(-ω-)zzZ", "night": "☾(˘ω˘)☆", "sleepycat": "(=˘ω˘=)zZ", "dream": "(￣o￣)zzZ",
}

font = ImageFont.truetype(sys.argv[1], 16)
out = os.path.join(sys.argv[2], "drawable-nodpi")
os.makedirs(out, exist_ok=True)
for name, text in EMOTES.items():
    mask = Image.new("1", (300, 16), 0)
    ImageDraw.Draw(mask).text((8, 0), text, font=font, fill=1)
    left, _, right, _ = mask.getbbox()
    mask = mask.crop((left, 0, right, 16)).convert("L")
    if mask.width > 128:
        sys.exit(f"{name} is too wide: {mask.width}")
    picture = Image.new("LA", mask.size, (255, 0))
    picture.putalpha(mask)
    picture.save(os.path.join(out, f"emote_{name}.png"))
