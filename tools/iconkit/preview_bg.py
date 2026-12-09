#!/usr/bin/env python3
"""Превью фонов: рисует VectorDrawable-паттерны поверх тематических «экранов»,
чтобы оценить читаемость текста и мягкость иллюстраций."""
from __future__ import annotations

import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from preview import ANDROID, Renderer  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RES = os.path.join(ROOT, "app/src/main/res/drawable")
OUT = sys.argv[1] if len(sys.argv) > 1 else "/tmp/preview"

SCREENS = {
    # name: (pattern, bg color, tint color, opacity, заголовок)
    "home": ("bg_pattern_home", (251, 245, 236), (150, 96, 52), 0.10, "Сегодня"),
    "kitchen": ("bg_pattern_kitchen", (246, 244, 236), (86, 106, 58), 0.10, "Рецепты"),
    "tasks": ("bg_pattern_tasks", (243, 244, 248), (70, 84, 140), 0.10, "Задачи"),
    "money": ("bg_pattern_money", (245, 243, 246), (96, 74, 130), 0.10, "Финансы"),
}

W, H = 360, 800


def tint(name, rgb):
    """Подменяет белый цвет в паттерне на цвет темы (в VD задан #FFFFFF)."""
    src = os.path.join(RES, f"{name}.xml")
    xml = open(src).read()
    xml = xml.replace('android:fillColor="#FFFFFF"', f'android:fillColor="#{rgb[0]:02X}{rgb[1]:02X}{rgb[2]:02X}"')
    xml = xml.replace('android:strokeColor="#FFFFFF"', f'android:strokeColor="#{rgb[0]:02X}{rgb[1]:02X}{rgb[2]:02X}"')
    xml = xml.replace('android:fillColor="#00000000"', 'android:fillColor="#00000000"')
    tmp = f"/tmp/preview/_tinted_{name}.xml"
    open(tmp, "w").write(xml)
    return tmp


def render_screen(key, opacity_scale=1.0):
    pattern, bg, tint_rgb, opacity, title = SCREENS[key]
    img = Image.new("RGBA", (W, H), bg + (255,))
    r = Renderer(size=W, ss=1)
    r.px = W
    r.size = W
    r.scale = W / 360.0
    tinted = tint(pattern, tint_rgb)
    # рендерим 360×800 отдельным рендерером
    rr = Renderer(size=W, ss=1)
    rr.px = W
    rr.scale = W / 360.0
    import xml.etree.ElementTree as ET
    root = ET.parse(tinted).getroot()
    canvas = img.copy()
    for p in root.findall("path"):
        d = p.get(ANDROID + "pathData")
        mask = Image.new("L", (W, H), 0)
        draw = ImageDraw.Draw(mask)
        for pts in __import__("preview").parse_path(d):
            draw.polygon([(x * (W / 360), y) for (x, y) in pts], fill=255)
        # цвет: fill или stroke
        fillc = p.get(ANDROID + "fillColor", "#00000000")
        strokec = p.get(ANDROID + "strokeColor")
        poly_pts = []
        for pts in __import__("preview").parse_path(d):
            poly_pts.extend([(x * (W / 360), y) for (x, y) in pts])
        if strokec:
            # stroke рендерим линией
            col = tuple(int(strokec[i:i + 2], 16) for i in (1, 3, 5))
            a = float(p.get(ANDROID + "strokeAlpha", 1)) * opacity * opacity_scale
            line = Image.new("RGBA", (W, H), (0, 0, 0, 0))
            ld = ImageDraw.Draw(line)
            width = max(1, round(float(p.get(ANDROID + "strokeWidth", 1)) * W / 360))
            for pts in __import__("preview").parse_path(d):
                ld.line([(x * (W / 360), y) for (x, y) in pts], fill=col + (int(255 * a),), width=width, joint="curve")
            canvas = Image.alpha_composite(canvas, line)
        elif fillc != "#00000000":
            col = tuple(int(fillc[i:i + 2], 16) for i in (1, 3, 5))
            a = float(p.get(ANDROID + "fillAlpha", 1)) * opacity * opacity_scale
            layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
            ld = ImageDraw.Draw(layer)
            ld.polygon(poly_pts, fill=col + (int(255 * a),))
            canvas = Image.alpha_composite(canvas, layer)
    # имитация контента: карточки и текст
    card = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    cd = ImageDraw.Draw(card)
    cd.rounded_rectangle([16, 120, W - 16, 236], radius=22, fill=(255, 255, 255, 242))
    cd.rounded_rectangle([16, 252, W // 2 - 8, 344], radius=22, fill=(255, 255, 255, 242))
    cd.rounded_rectangle([W // 2 + 8, 252, W - 16, 344], radius=22, fill=(255, 255, 255, 242))
    canvas = Image.alpha_composite(canvas, card)
    # заголовок и подписи
    cd2 = ImageDraw.Draw(canvas)
    from PIL import ImageFont
    title_font = ImageFont.truetype("/tmp/fonts/MPLUSRounded1c-Bold.ttf", 34)
    body_font = ImageFont.truetype("/tmp/fonts/MPLUSRounded1c-Regular.ttf", 17)
    cd2.text((26, 54), title, fill=(46, 40, 36, 255), font=title_font)
    cd2.text((30, 146), "Дома тёплый свет —", fill=(90, 82, 76, 255), font=body_font)
    cd2.text((30, 172), "и все дома.", fill=(90, 82, 76, 255), font=body_font)
    cd2.rounded_rectangle([16, 720, W - 16, 768], radius=24, fill=(255, 255, 255, 235))
    return canvas


def main():
    os.makedirs(OUT, exist_ok=True)
    tiles = []
    for k in SCREENS:
        scale = float(os.environ.get('DUO_BG_SCALE', '1.0'))
        img = render_screen(k, opacity_scale=scale)
        img.convert("RGB").save(os.path.join(OUT, f"screen_{k}.png"))
        tiles.append(img.convert("RGB"))
    # сетка 2×2 + строка «тёмная тема» с 6% и 20%
    pad = 24
    sheet = Image.new("RGB", (W * 4 + pad * 5, H + pad * 2), (238, 236, 232))
    for i, t in enumerate(tiles):
        sheet.paste(t, (pad + i * (W + pad), pad))
    sheet.save(os.path.join(OUT, "backgrounds_sheet.png"))
    print("backgrounds ->", OUT)


if __name__ == "__main__":
    main()
