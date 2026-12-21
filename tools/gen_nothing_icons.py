#!/usr/bin/env python3
"""
Генератор иконок Duo трассировкой из утверждённых AI-генераций (1 к 1).

Источники истины (коммитятся в docs/design/):
  • logo_nothing_v3.png   — знак «две фигуры» (белый диск, чёрные фигуры, красный акцент);
  • icons_nothing_sheet.png — лист 12 функциональных иконок (4×3 по 362 px).

Каждый вектор получается трассировкой растровой маски (potracer, IoU ≥ 0.98
печатается при каждом запуске), поэтому повторный запуск воспроизводит
одобрённый вид, а не «рисунок примитивами на глаз». Красный акцент заменён
на маленькое красное сердечко (решение от 21.12.2026) — позиция и размер
берутся из растрa, форма — параметрическая.

Пишет:
  • res/drawable/ic_fg_{light,dark,nothing,cozy}.xml — базовые foreground (108 dp);
  • res/drawable/ic_mono.xml, ic_mono_cozy.xml      — монохромные слои (белые);
  • res/drawable/ic_feat_<key>.xml ×12               — функциональные иконки;
  • docs/design/concept_icon_{light,dark,nothing,cozy}.png;
  • docs/design/icons_sheet.png, icons_feat_sheet.png.

Цвета фигур Light/Dark/Cozy сохранены (терракота+шалфей, лаванда+персик,
какао) — формы подогнаны под концепт; Nothing = чёрные фигуры на белом диске.

Зверо-пак не трогает: его владелец — tools/gen_icons.py.
Запуск: python3 tools/gen_nothing_icons.py
  (нужны Pillow, numpy, scipy, potracer: pip install Pillow numpy scipy potracer)
"""
from __future__ import annotations

import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import numpy as np
import potrace
import scipy.ndimage as ndi
from PIL import Image, ImageDraw, ImageFont

import gen_icons as g
from gen_icons import IconSpec, Shape, circle

ROOT = g.ROOT
RES = g.RES
DOCS = g.DOCS
DRAW = os.path.join(RES, "drawable")

SRC_LOGO = os.path.join(DOCS, "logo_nothing_v3.png")
SRC_SHEET = os.path.join(DOCS, "icons_nothing_sheet.png")
CELL = 362          # размер ячейки листа (1448/4 = 1086/3 = 362)
SHEET_BG = "#E9E9E9"

INK = "#000000"
DISC = "#FFFFFF"
DOT = "#D71921"     # NothingRed из DuoTheme — цвет сердечка знака и фич-иконок
ATTR = "трассировано tools/gen_nothing_icons.py"

HEART_GAIN = 1.15   # сердечко чуть больше точки, чтобы читалось


# ---------------------------------------------------------------- вектор

def xml_vector(shapes: list[Shape], comment: str) -> str:
    """Локальная копия gen_icons.xml_vector со своей атрибуцией."""
    out = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f"<!-- {comment} ({ATTR}) -->",
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        '    android:width="108dp" android:height="108dp"',
        '    android:viewportWidth="108" android:viewportHeight="108">',
    ]
    for sh in shapes:
        extra = ' android:fillType="evenOdd"' if sh.even_odd else ""
        out.append(f'    <path android:fillColor="{sh.fill}"{extra} android:pathData="{sh.d}" />')
    out.append("</vector>")
    return "\n".join(out) + "\n"


# ------------------------------------------------------- трассировка маски

def _seg_pts(s):
    if s.is_corner:
        return [(s.c.x, s.c.y), (s.end_point.x, s.end_point.y)]
    return [(s.c1.x, s.c1.y), (s.c2.x, s.c2.y), (s.end_point.x, s.end_point.y)]


def _curve_bbox(c):
    xs = [c.start_point.x]
    ys = [c.start_point.y]
    for s in c.segments:
        for q in _seg_pts(s):
            xs.append(q[0])
            ys.append(q[1])
    return min(xs), min(ys), max(xs), max(ys)


def trace_mask(mask: np.ndarray, xf, turd: int = 2, tol: float = 10.0):
    """Трассирует чёрный glyph (True) → PathBuilder в координатах viewport.

    xf(x, y) — аффинное преобразование пикселей → 108×108.
    Полярность определяется пробником по bbox (potracer: трассирует False).
    """
    ys, xs = np.where(mask)
    if len(xs) == 0:
        raise RuntimeError("empty mask")
    mb = (xs.min(), ys.min(), xs.max(), ys.max())
    for arr in (mask, ~mask):
        path = potrace.Bitmap(arr).trace(turdsize=turd, alphamax=1.0,
                                         opticurve=1, opttolerance=0.2)
        bx0 = by0 = 1e9
        bx1 = by1 = -1e9
        for c in path.curves:
            x0, y0, x1, y1 = _curve_bbox(c)
            bx0, by0 = min(bx0, x0), min(by0, y0)
            bx1, by1 = max(bx1, x1), max(by1, y1)
        if (abs(bx0 - mb[0]) < tol and abs(by0 - mb[1]) < tol
                and abs(bx1 - mb[2]) < tol and abs(by1 - mb[3]) < tol):
            pb = g.PathBuilder()
            for c in path.curves:
                px, py = xf(c.start_point.x, c.start_point.y)
                pb.M(px, py)
                for s in c.segments:
                    if s.is_corner:
                        qx, qy = xf(s.c.x, s.c.y)
                        pb.L(qx, qy)
                        rx, ry = xf(s.end_point.x, s.end_point.y)
                        pb.L(rx, ry)
                    else:
                        a = xf(s.c1.x, s.c1.y)
                        b = xf(s.c2.x, s.c2.y)
                        e = xf(s.end_point.x, s.end_point.y)
                        pb.C(a[0], a[1], b[0], b[1], e[0], e[1])
                pb.Z()
            return pb
    raise RuntimeError("polarity unresolved")


def fill_evenodd(polys, w, h) -> np.ndarray:
    """Растеризация набора полигонов по правилу even-odd (как fillType evenOdd)."""
    edges = []
    for pg in polys:
        pts = [(float(x), float(y)) for x, y in pg]
        n = len(pts)
        for i in range(n):
            x0, y0 = pts[i]
            x1, y1 = pts[(i + 1) % n]
            if y0 != y1:
                edges.append((y0, x0, y1, x1))
    mask = np.zeros((h, w), dtype=bool)
    for y in range(h):
        yc = y + 0.5
        xs = []
        for y0, x0, y1, x1 in edges:
            if (y0 <= yc < y1) or (y1 <= yc < y0):
                t = (yc - y0) / (y1 - y0)
                xs.append(x0 + t * (x1 - x0))
        xs.sort()
        for i in range(0, len(xs) - 1, 2):
            a = max(0, int(math.ceil(xs[i] - 0.5)))
            b = min(w, int(math.floor(xs[i + 1] - 0.5)) + 1)
            if b > a:
                mask[y, a:b] = True
    return mask


def shape_iou(pb, mask: np.ndarray) -> float:
    h, w = mask.shape
    got = fill_evenodd(pb.polys, w, h)
    return float((got & mask).sum() / max((got | mask).sum(), 1))


# ---------------------------------------------------------------- сердечко

def _heart_points(n: int = 48):
    pts = []
    for i in range(n):
        t = 2 * math.pi * i / n
        x = 16 * math.sin(t) ** 3
        y = 13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t)
        pts.append((x, -y))  # ось Y вниз (как в viewport)
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    x0, x1 = min(xs), max(xs)
    y0, y1 = min(ys), max(ys)
    norm = [((x - x0) / (x1 - x0), (y - y0) / (y1 - y0)) for x, y in pts]
    return norm, (x1 - x0) / (y1 - y0)


HEART_NORM, HEART_AR = _heart_points()


def heart_shape(cx: float, cy: float, w: float, fill: str) -> Shape:
    """Маленькое сердечко: bbox шириной w, центр (cx, cy), форма параметрическая."""
    h = w / HEART_AR
    pb = g.PathBuilder()
    first = True
    for u, v in HEART_NORM:
        x = cx + (u - 0.5) * w
        y = cy + (v - 0.5) * h
        if first:
            pb.M(x, y)
            first = False
        else:
            pb.L(x, y)
    pb.Z()
    return pb.build(fill)


# ------------------------------------------------------------ источник: знак

class LogoArt:
    def __init__(self, disc_r, glyph, glyph_l, glyph_r, heart_c, heart_w, ious):
        self.disc_r = disc_r
        self.glyph = glyph          # обе фигуры одним контуром
        self.glyph_l = glyph_l      # левая фигура (для цветных вариантов)
        self.glyph_r = glyph_r
        self.heart_c = heart_c      # (x, y) в 108×108
        self.heart_w = heart_w
        self.ious = ious            # dict для отчёта


def load_logo() -> LogoArt:
    im = np.array(Image.open(SRC_LOGO).convert("RGB")).astype(int)
    h, w = im.shape[:2]
    R, G, B = im[..., 0], im[..., 1], im[..., 2]
    red = (R > 120) & (R > G * 2) & (R > B * 2)
    black = (im.max(axis=2) < 110) & ~red
    white = im.min(axis=2) > 238
    wys, wxs = np.where(white)
    dcx, dcy = (wxs.min() + wxs.max()) / 2, (wys.min() + wys.max()) / 2
    dr = ((wxs.max() - wxs.min()) + (wys.max() - wys.min())) / 4
    s = 108.0 / w
    xf = lambda x, y: ((x - dcx) * s + 54.0, (y - dcy) * s + 54.0)

    glyph = trace_mask(black, xf)
    mid = int(round(dcx))
    # обе половины — в полнокадровых координатах листа (иначе правая получает
    # двойной сдвиг и уезжает за край кадра)
    mask_l = black.copy()
    mask_l[:, mid:] = False
    mask_r = black.copy()
    mask_r[:, :mid] = False
    glyph_l = trace_mask(mask_l, xf)
    glyph_r = trace_mask(mask_r, xf)

    rys, rxs = np.where(red)
    rcx, rcy = rxs.mean(), rys.mean()
    rd = max(rxs.max() - rxs.min() + 1, rys.max() - rys.min() + 1)
    hx, hy = xf(rcx, rcy)
    heart_w = rd * s * HEART_GAIN

    # самопроверка на уменьшенной копии (быстро и стабильно)
    small = 512
    k = small / w
    src = np.array(Image.fromarray((black * 255).astype(np.uint8))
                   .resize((small, small), Image.NEAREST)) > 128
    pb_small = trace_mask(black, lambda x, y: (x * k, y * k))
    ious = {"glyph": shape_iou(pb_small, src)}
    print(f"[logo] disc c=({dcx:.0f},{dcy:.0f}) r={dr:.0f}  IoU={ious['glyph']:.4f}")
    return LogoArt(dr * s, glyph, glyph_l, glyph_r, (hx, hy), heart_w, ious)


# ------------------------------------------------- источник: 12 иконок

class FeatArt:
    def __init__(self, key, disc_r, glyph, heart_c, heart_w, iou):
        self.key = key
        self.disc_r = disc_r
        self.glyph = glyph          # уже в координатах 108×108
        self.heart_c = heart_c
        self.heart_w = heart_w
        self.iou = iou


KEYS = ["tasks", "shopping", "finance", "calendar", "home", "recipes",
        "care", "parcels", "widget", "notes", "photos", "pair"]
TITLES = ["Задачи", "Покупки", "Финансы", "Календарь", "Дом", "Рецепты",
          "Забота", "Посылки", "Виджет", "Заметки", "Фото", "Пара"]


def load_features() -> list[FeatArt]:
    sheet = np.array(Image.open(SRC_SHEET).convert("RGB")).astype(int)
    sh, sw = sheet.shape[:2]
    white = sheet.min(axis=2) > 238
    lab, n = ndi.label(white)
    sizes = ndi.sum(white, lab, range(1, n + 1))
    discs = []
    for i in range(1, n + 1):
        if sizes[i - 1] > 15000:
            ys, xs = np.where(lab == i)
            discs.append((xs.min(), ys.min(), xs.max(), ys.max()))
    if len(discs) != 12:
        raise RuntimeError(f"expected 12 discs, found {len(discs)}")
    # порядок строк сверху вниз, слева направо — как в FEATURES
    discs.sort(key=lambda b: (((b[1] + b[3]) // 2) // (CELL // 2), (b[0] + b[2]) // 2))

    s = 108.0 / CELL
    out = []
    for key, (x0, y0, x1, y1) in zip(KEYS, discs):
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        r = ((x1 - x0) + (y1 - y0)) / 4
        pad = int(r * 0.75)
        rx0, ry0 = max(0, x0 - pad), max(0, y0 - pad)
        rx1, ry1 = min(sw, x1 + pad), min(sh, y1 + pad)
        reg = sheet[ry0:ry1, rx0:rx1]
        R, G, B = reg[..., 0], reg[..., 1], reg[..., 2]
        red = (R > 120) & (R > G * 2) & (R > B * 2)
        black = (reg.max(axis=2) < 110) & ~red
        # центр диска в координатах региона
        ox, oy = cx - rx0, cy - ry0
        xf = lambda x, y, _ox=ox, _oy=oy: ((x - _ox) * s + 54.0, (y - _oy) * s + 54.0)
        glyph = trace_mask(black, xf)
        iou = _region_iou(glyph, black, xf)
        rys, rxs = np.where(red)
        rcx, rcy = rxs.mean(), rys.mean()
        rd = max(rxs.max() - rxs.min() + 1, rys.max() - rys.min() + 1)
        hx, hy = xf(rcx, rcy)
        out.append(FeatArt(key, r * s, glyph, (hx, hy), rd * s * HEART_GAIN, iou))
        print(f"[feat] {key:9s} disc_r={r * s:.1f}  IoU={iou:.4f}")
    return out


def _region_iou(pb, black: np.ndarray, xf) -> float:
    """IoU в пиксельной системе региона: инвертируем xf (без поворота)."""
    x_a, _ = xf(0.0, 0.0)
    x_b, _ = xf(1.0, 0.0)
    _, y_a = xf(0.0, 0.0)
    _, y_b = xf(0.0, 1.0)
    scale, scale_y = x_b - x_a, y_b - y_a
    off = (54.0 - x_a) / scale
    off_y = (54.0 - y_a) / scale_y

    def inv(v, u):
        return ((v - 54.0) / scale + off, (u - 54.0) / scale_y + off_y)

    h, w = black.shape
    polys = [[inv(x, y) for x, y in pg] for pg in pb.polys]
    got = fill_evenodd(polys, w, h)
    return float((got & black).sum() / max((got | black).sum(), 1))


# ------------------------------------------------------------- сборка фигур

def base_shapes(variant: str, logo: LogoArt) -> list[Shape]:
    """light/dark/nothing/cozy/mono — цвета сохранены, формы из концепта."""
    disc = circle(54, 54, logo.disc_r, DISC)
    if variant == "nothing":
        return [disc,
                logo.glyph.build(INK, even_odd=True),
                heart_shape(*logo.heart_c, logo.heart_w, DOT)]
    if variant == "light":
        return [logo.glyph_l.build("#C9825B", even_odd=True),
                logo.glyph_r.build("#7FA37F", even_odd=True),
                heart_shape(*logo.heart_c, logo.heart_w, "#E0585B")]
    if variant == "dark":
        return [logo.glyph_l.build("#B9A7FF", even_odd=True),
                logo.glyph_r.build("#FFB38A", even_odd=True),
                heart_shape(*logo.heart_c, logo.heart_w, "#FF7A7A")]
    if variant == "cozy":
        return [logo.glyph.build("#8C5E4A", even_odd=True),
                heart_shape(*logo.heart_c, logo.heart_w, "#E0585B")]
    if variant == "mono":
        return [logo.glyph.build(DISC, even_odd=True),
                heart_shape(*logo.heart_c, logo.heart_w, DISC)]
    raise ValueError(variant)


def feat_shapes(art: FeatArt) -> list[Shape]:
    return [circle(54, 54, art.disc_r, DISC),
            art.glyph.build(INK, even_odd=True),
            heart_shape(*art.heart_c, art.heart_w, DOT)]


# ------------------------------------------------------------------ превью

def render_tile(spec: IconSpec, size: int = 256, mono: bool = False) -> Image.Image:
    """Копия gen_icons.render_png, но even-odd рисуется для любого числа контуров."""
    S = 8
    big = 108 * S
    bg = ("#1B1A24" if spec.mono_bg_dark or mono else spec.bg)
    if mono:
        bg = "#6B6B6B"
    img = Image.new("RGB", (big, big), bg)
    for sh in spec.shapes:
        if mono and not sh.mono:
            continue
        col = "#FFFFFF" if mono else sh.fill
        if sh.even_odd:
            polys = [[(x * S, y * S) for x, y in pg] for pg in sh.polys]
            m = fill_evenodd(polys, big, big)
            layer = Image.new("L", (big, big), 0)
            layer.paste(Image.fromarray((m * 255).astype(np.uint8)))
            img.paste(Image.new("RGB", (big, big), col), (0, 0), layer)
            continue
        d = ImageDraw.Draw(img)
        for pg in sh.polys:
            if len(pg) >= 3:
                d.polygon([(x * S, y * S) for x, y in pg], fill=col)
    crop = img.crop((18 * S, 18 * S, 90 * S, 90 * S))
    mask = Image.new("L", crop.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, crop.size[0] - 1, crop.size[1] - 1],
        radius=int(crop.size[0] * 0.28), fill=255)
    out = Image.new("RGBA", crop.size, (0, 0, 0, 0))
    out.paste(crop, (0, 0), mask)
    return out.resize((size, size), Image.LANCZOS)


def render_feat(shapes: list[Shape], size: int, bg_hex: str) -> Image.Image:
    """Плитка фич-иконки: полный кадр 108 (диск — часть иконки)."""
    s = 8
    big = 108 * s
    img = Image.new("RGB", (big, big), bg_hex)
    for sh in shapes:
        if sh.even_odd:
            polys = [[(x * s, y * s) for x, y in pg] for pg in sh.polys]
            m = fill_evenodd(polys, big, big)
            layer = Image.fromarray((m * 255).astype(np.uint8))
            img.paste(Image.new("RGB", (big, big), sh.fill), (0, 0), layer)
            continue
        d = ImageDraw.Draw(img)
        for pg in sh.polys:
            if len(pg) >= 3:
                d.polygon([(x * s, y * s) for x, y in pg], fill=sh.fill)
    return img.resize((size, size), Image.LANCZOS)


FONT_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"


def _font(sz):
    return ImageFont.truetype(FONT_BOLD, sz)


def _center_text(d, xy, text, font, fill):
    box = d.textbbox((0, 0), text, font=font)
    d.text((xy[0] - (box[2] - box[0]) / 2, xy[1]), text, font=font, fill=fill)


def base_sheet(tiles):
    pad, gap, sz = 32, 32, 256
    w = pad * 2 + sz * 4 + gap * 3
    h = pad + sz + 14 + 30 + pad
    img = Image.new("RGB", (w, h), "#FFFFFF")
    f = _font(22)
    for i, (tile, label) in enumerate(tiles):
        x = pad + i * (sz + gap)
        img.paste(tile, (x, pad), tile)
        _center_text(d := ImageDraw.Draw(img), (x + sz / 2, pad + sz + 14), label, f, "#333333")
        del d
    return img


def feat_sheet(tiles):
    pad, gap, sz = 40, 32, 160
    w = pad * 2 + sz * 4 + gap * 3
    row_h = sz + 8 + 28
    h = pad * 2 + row_h * 3 + gap * 2
    img = Image.new("RGB", (w, h), SHEET_BG)
    d = ImageDraw.Draw(img)
    f = _font(20)
    for i, (tile, label) in enumerate(tiles):
        col, row = i % 4, i // 4
        x = pad + col * (sz + gap)
        y = pad + row * (row_h + gap)
        img.paste(tile, (x, y))
        _center_text(d, (x + sz / 2, y + sz + 8), label, f, "#333333")
    return img


# ------------------------------------------------------------------ main

BASE = [
    ("light", "DuoIconLight", "Светлая", "#FFF4E6",
     "DuoIconLight: фигуры (терракота + шалфей), красное сердечко — формы из концепта"),
    ("dark", "DuoIconDark", "Тёмная", "#1B1A24",
     "DuoIconDark: фигуры (лаванда + персик), красное сердечко — формы из концепта"),
    ("nothing", "DuoIconNothing", "Nothing", "#FFFFFF",
     "DuoIconNothing: белый диск, чёрные фигуры, красное сердечко #D71921 — трассировка logo_nothing_v3.png"),
    ("cozy", "DuoIconCozy", "Уютная", "#F6E3D3",
     "DuoIconCozy: фигуры какао, красное сердечко — формы из концепта"),
]


def main():
    written = []

    def emit(name, text):
        path = os.path.join(DRAW, name)
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(text)
        written.append(path)

    logo = load_logo()
    feats = load_features()

    # базовые foreground + монохром
    for key, alias, title, bg, comment in BASE:
        emit(f"ic_fg_{key}.xml", xml_vector(base_shapes(key, logo), comment))
    emit("ic_mono.xml", xml_vector(
        base_shapes("mono", logo),
        "Моно-слой Duo: две фигуры и сердечко (белые) — трассировка концепта"))
    emit("ic_mono_cozy.xml", xml_vector(
        base_shapes("mono", logo),
        "Моно-слой Duo (уётный вариант): две фигуры и сердечко (белые)"))

    # функциональные иконки №27–38
    for i, (art, title) in enumerate(zip(feats, TITLES)):
        comment = (f'Функциональная иконка Duo «{title}» (№{27 + i}): белый диск, '
                   f'чёрный глиф, красное сердечко — трассировка icons_nothing_sheet.png')
        emit(f"ic_feat_{art.key}.xml", xml_vector(feat_shapes(art), comment))

    # плитки README (концепты базовых иконок)
    for key, alias, title, bg, _c in BASE:
        spec = IconSpec(key, alias, title, bg, base_shapes(key, logo))
        tile = render_tile(spec, size=256)
        path = os.path.join(DOCS, f"concept_icon_{key}.png")
        tile.save(path)
        written.append(path)

    # лист базовых иконок
    tiles = []
    for i, (key, alias, title, bg, _c) in enumerate(BASE):
        spec = IconSpec(key, alias, title, bg, base_shapes(key, logo))
        tiles.append((render_tile(spec, size=256), f"№0{i + 1} · {title}"))
    path = os.path.join(DOCS, "icons_sheet.png")
    base_sheet(tiles).save(path)
    written.append(path)

    # лист функциональных иконок
    tiles = []
    for i, (art, title) in enumerate(zip(feats, TITLES)):
        tiles.append((render_feat(feat_shapes(art), 160, SHEET_BG), f"№{27 + i} · {title}"))
    path = os.path.join(DOCS, "icons_feat_sheet.png")
    feat_sheet(tiles).save(path)
    written.append(path)

    for p in written:
        print("wrote", os.path.relpath(p, ROOT))


if __name__ == "__main__":
    main()
