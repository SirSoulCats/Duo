#!/usr/bin/env python3
"""
Генератор пака иконок Duo («зверо-иконки») и фигур для фоновых узоров.

Из одного описания фигур (простые примитивы в системе координат 108×108 adaptive-icon):
  • res/drawable/ic_fg_<name>.xml      — цветной foreground;
  • res/drawable/ic_mono_<name>.xml    — одноцветный <monochrome>-слой (силуэты);
  • res/mipmap-anydpi-v26/ic_launcher_<name>.xml — adaptive-icon;
  • res/values/ic_pack_colors.xml      — цвета фонов;
  • core/theme/AnimalFigures.kt        — pathData фигур для фоновых узоров (Compose Canvas);
  • docs/design/pack/<name>.png + docs/design/icons_pack_sheet.png — превью.

Запуск: python3 tools/gen_icons.py   (нужен Pillow)
"""
from __future__ import annotations

import math
import os
import sys
from dataclasses import dataclass, field

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")
KT_OUT = os.path.join(ROOT, "app/src/main/java/app/duo/home/core/theme/AnimalFigures.kt")
DOCS = os.path.join(ROOT, "docs/design")
K = 0.5522847498  # кубическая аппроксимация дуги

# ------------------------------------------------------------------ примитивы


@dataclass
class Shape:
    d: str                       # pathData (M/L/C/Z, абсолютные координаты)
    polys: list                  # список полигонов (для Pillow)
    fill: str                    # #RRGGBB
    mono: bool = True            # попадает ли в monochrome-слой
    role: str = "BODY"           # роль для фонового узора: BODY | LIGHT | DETAIL | ACCENT
    even_odd: bool = False


def _fmt(v: float) -> str:
    s = f"{v:.2f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def _bezier(p0, p1, p2, p3, n=14):
    pts = []
    for i in range(1, n + 1):
        t = i / n
        mt = 1 - t
        x = mt**3 * p0[0] + 3 * mt**2 * t * p1[0] + 3 * mt * t**2 * p2[0] + t**3 * p3[0]
        y = mt**3 * p0[1] + 3 * mt**2 * t * p1[1] + 3 * mt * t**2 * p2[1] + t**3 * p3[1]
        pts.append((x, y))
    return pts


class PathBuilder:
    """Собирает pathData и одновременно сглаженный полигон."""

    def __init__(self):
        self.cmds: list[str] = []
        self.polys: list[list] = []
        self.cur: list = []
        self.pos = (0.0, 0.0)

    def M(self, x, y):
        if self.cur:
            self.polys.append(self.cur)
        self.cur = [(x, y)]
        self.pos = (x, y)
        self.cmds.append(f"M{_fmt(x)},{_fmt(y)}")
        return self

    def L(self, x, y):
        self.cur.append((x, y))
        self.pos = (x, y)
        self.cmds.append(f"L{_fmt(x)},{_fmt(y)}")
        return self

    def C(self, x1, y1, x2, y2, x, y):
        self.cur.extend(_bezier(self.pos, (x1, y1), (x2, y2), (x, y)))
        self.pos = (x, y)
        self.cmds.append(f"C{_fmt(x1)},{_fmt(y1)} {_fmt(x2)},{_fmt(y2)} {_fmt(x)},{_fmt(y)}")
        return self

    def Z(self):
        self.cmds.append("Z")
        if self.cur:
            self.polys.append(self.cur)
        self.cur = []
        return self

    def build(self, fill, mono=True, role="BODY", even_odd=False) -> Shape:
        if self.cur:
            self.polys.append(self.cur)
            self.cur = []
        return Shape(" ".join(self.cmds), self.polys, fill, mono, role, even_odd)


def _rot(px, py, cx, cy, deg):
    a = math.radians(deg)
    dx, dy = px - cx, py - cy
    return (cx + dx * math.cos(a) - dy * math.sin(a), cy + dx * math.sin(a) + dy * math.cos(a))


def ellipse_path(pb: PathBuilder, cx, cy, rx, ry, rot=0.0, ccw=False):
    """Добавляет эллипс в PathBuilder 4 кубическими кривыми."""
    kx, ky = rx * K, ry * K
    pts = [
        (cx + rx, cy), (cx + rx, cy + ky), (cx + kx, cy + ry), (cx, cy + ry),
        (cx - kx, cy + ry), (cx - rx, cy + ky), (cx - rx, cy),
        (cx - rx, cy - ky), (cx - kx, cy - ry), (cx, cy - ry),
        (cx + kx, cy - ry), (cx + rx, cy - ky), (cx + rx, cy),
    ]
    if ccw:
        pts = pts[::-1]
    if rot:
        pts = [_rot(x, y, cx, cy, rot) for x, y in pts]
    pb.M(*pts[0])
    for i in range(0, 12, 3):
        pb.C(*pts[i + 1], *pts[i + 2], *pts[i + 3])
    pb.Z()
    return pb


def ellipse(cx, cy, rx, ry, fill, rot=0.0, mono=True, role="BODY") -> Shape:
    return ellipse_path(PathBuilder(), cx, cy, rx, ry, rot).build(fill, mono, role)


def circle(cx, cy, r, fill, mono=True, role="BODY") -> Shape:
    return ellipse(cx, cy, r, r, fill, 0, mono, role)


def ring(cx, cy, r_out, r_in, fill, mono=True, role="BODY") -> Shape:
    pb = PathBuilder()
    ellipse_path(pb, cx, cy, r_out, r_out)
    ellipse_path(pb, cx, cy, r_in, r_in, ccw=True)
    return pb.build(fill, mono, role, even_odd=True)


def poly(points, fill, mono=True, role="BODY") -> Shape:
    pb = PathBuilder()
    pb.M(*points[0])
    for p in points[1:]:
        pb.L(*p)
    pb.Z()
    return pb.build(fill, mono, role)


def rrect(x, y, w, h, r, fill, mono=True, role="BODY") -> Shape:
    r = min(r, w / 2, h / 2)
    k = r * K
    pb = PathBuilder()
    pb.M(x + r, y).L(x + w - r, y).C(x + w - r + k, y, x + w, y + r - k, x + w, y + r)
    pb.L(x + w, y + h - r).C(x + w, y + h - r + k, x + w - r + k, y + h, x + w - r, y + h)
    pb.L(x + r, y + h).C(x + r - k, y + h, x, y + h - r + k, x, y + h - r)
    pb.L(x, y + r).C(x, y + r - k, x + r - k, y, x + r, y).Z()
    return pb.build(fill, mono, role)


def heart(cx, cy, s, fill, mono=True, role="ACCENT") -> Shape:
    pb = PathBuilder()
    pb.M(cx, cy + 0.45 * s)
    pb.C(cx - 0.10 * s, cy + 0.35 * s, cx - 0.50 * s, cy + 0.10 * s, cx - 0.50 * s, cy - 0.15 * s)
    pb.C(cx - 0.50 * s, cy - 0.35 * s, cx - 0.36 * s, cy - 0.45 * s, cx - 0.25 * s, cy - 0.45 * s)
    pb.C(cx - 0.12 * s, cy - 0.45 * s, cx, cy - 0.35 * s, cx, cy - 0.22 * s)
    pb.C(cx, cy - 0.35 * s, cx + 0.12 * s, cy - 0.45 * s, cx + 0.25 * s, cy - 0.45 * s)
    pb.C(cx + 0.36 * s, cy - 0.45 * s, cx + 0.50 * s, cy - 0.35 * s, cx + 0.50 * s, cy - 0.15 * s)
    pb.C(cx + 0.50 * s, cy + 0.10 * s, cx + 0.10 * s, cy + 0.35 * s, cx, cy + 0.45 * s).Z()
    return pb.build(fill, mono, role)


def star(cx, cy, R, r, fill, n=5, mono=True, role="ACCENT") -> Shape:
    pts = []
    for i in range(2 * n):
        a = math.radians(-90 + i * 180 / n)
        rad = R if i % 2 == 0 else r
        pts.append((cx + rad * math.cos(a), cy + rad * math.sin(a)))
    return poly(pts, fill, mono, role)


def crescent(cx, cy, R, dx, r2, fill, mono=True, role="BODY") -> Shape:
    """Серп: круг R минус круг r2, смещённый на dx вправо. Дуги аппроксимируем кубиками."""
    # точки пересечения окружностей
    d = abs(dx)
    a = (R * R - r2 * r2 + d * d) / (2 * d)
    h = math.sqrt(max(R * R - a * a, 0))
    px = cx + a * (1 if dx > 0 else -1)
    p_top, p_bot = (px, cy - h), (px, cy + h)
    pb = PathBuilder()

    def arc(ccx, ccy, rad, a0, a1, segs):
        # добавляет дугу от угла a0 к a1 (радианы) кубиками
        step = (a1 - a0) / segs
        for i in range(segs):
            t0, t1 = a0 + i * step, a0 + (i + 1) * step
            alpha = 4 / 3 * math.tan((t1 - t0) / 4)
            x0, y0 = ccx + rad * math.cos(t0), ccy + rad * math.sin(t0)
            x3, y3 = ccx + rad * math.cos(t1), ccy + rad * math.sin(t1)
            x1, y1 = x0 - alpha * rad * math.sin(t0), y0 + alpha * rad * math.cos(t0)
            x2, y2 = x3 + alpha * rad * math.sin(t1), y3 - alpha * rad * math.cos(t1)
            pb.C(x1, y1, x2, y2, x3, y3)

    ang_top = math.atan2(p_top[1] - cy, p_top[0] - cx)
    ang_bot = math.atan2(p_bot[1] - cy, p_bot[0] - cx)
    pb.M(*p_top)
    # большая дуга по часовой (в экранных координатах) через левую сторону
    if dx > 0:
        arc(cx, cy, R, ang_top, ang_bot - 2 * math.pi, 8)  # через левую сторону
    else:
        arc(cx, cy, R, ang_top, ang_bot, 8)
    c2x = cx + dx
    ang2_bot = math.atan2(p_bot[1] - cy, p_bot[0] - c2x)
    ang2_top = math.atan2(p_top[1] - cy, p_top[0] - c2x)
    if dx > 0:
        arc(c2x, cy, r2, ang2_bot, ang2_top + 2 * math.pi, 6)  # через левую сторону малого круга
    else:
        arc(c2x, cy, r2, ang2_bot, ang2_top, 6)
    pb.Z()
    return pb.build(fill, mono, role)


def ear(cx, cy, r, ang_deg, length, half_width_deg, fill, mono=True, role="BODY") -> Shape:
    """Треугольное ухо: основание на окружности головы (чуть внутри), кончик наружу."""
    a0 = math.radians(ang_deg - half_width_deg)
    a1 = math.radians(ang_deg + half_width_deg)
    am = math.radians(ang_deg)
    rin = r * 0.75
    p0 = (cx + rin * math.cos(a0), cy - rin * math.sin(a0))
    p1 = (cx + rin * math.cos(a1), cy - rin * math.sin(a1))
    tip = (cx + (r + length) * math.cos(am), cy - (r + length) * math.sin(am))
    return poly([p0, tip, p1], fill, mono, role)


def eyes(cx, cy, dx=4.5, dy=-1.0, r=1.5, fill="#2E2A33"):
    return [circle(cx - dx, cy + dy, r, fill, mono=False, role="DETAIL"),
            circle(cx + dx, cy + dy, r, fill, mono=False, role="DETAIL")]


def blush(cx, cy, dx=7.5, dy=3.0, r=2.0, fill="#F4B4B4"):
    return [circle(cx - dx, cy + dy, r, fill, mono=False, role="LIGHT"),
            circle(cx + dx, cy + dy, r, fill, mono=False, role="LIGHT")]


# ------------------------------------------------------------------ фигуры


@dataclass
class IconSpec:
    key: str            # cats
    alias: str          # DuoIconCats
    title: str          # Два котика
    bg: str             # фон adaptive-icon
    shapes: list = field(default_factory=list)
    mono_bg_dark: bool = False  # для превью monochrome


HEART = "#E0585B"
INK = "#2E2A33"


def round_ear(cx, cy, r, ang_deg, length, half_width_deg, fill, mono=True, role="BODY") -> Shape:
    """Мягкое округлое ухо: основание на окружности, скруглённый кончик."""
    a0 = math.radians(ang_deg - half_width_deg)
    a1 = math.radians(ang_deg + half_width_deg)
    am = math.radians(ang_deg)
    rin = r * 0.8
    p0 = (cx + rin * math.cos(a0), cy - rin * math.sin(a0))
    p1 = (cx + rin * math.cos(a1), cy - rin * math.sin(a1))
    tip = (cx + (r + length) * math.cos(am), cy - (r + length) * math.sin(am))
    # контрольные точки: тянем стороны к кончику, кончик скругляем
    c0 = (cx + (r + length * 0.55) * math.cos(a0), cy - (r + length * 0.55) * math.sin(a0))
    c1 = (cx + (r + length * 0.55) * math.cos(a1), cy - (r + length * 0.55) * math.sin(a1))
    pb = PathBuilder()
    pb.M(*p0).C(c0[0], c0[1], tip[0] - (tip[0] - c0[0]) * 0.25, tip[1] - (tip[1] - c0[1]) * 0.25, *tip)
    pb.C(tip[0] - (tip[0] - c1[0]) * 0.25, tip[1] - (tip[1] - c1[1]) * 0.25, c1[0], c1[1], *p1).Z()
    return pb.build(fill, mono, role)


def cats() -> IconSpec:
    s = []
    for cx, col, inner, d in ((41, "#8E8A98", "#F4C2C2", 1), (67, "#E8A26B", "#F8D3B8", -1)):
        cy, rx, ry = 60, 13, 12
        for ang in (125, 55):
            s.append(round_ear(cx, cy, 12.2, ang, 6, 17, col))
            s.append(round_ear(cx, cy, 12.2, ang, 3.6, 9, inner, mono=False, role="LIGHT"))
        s.append(ellipse(cx, cy, rx, ry, col))
        # мордочка: светлая область и щёчки
        s.append(ellipse(cx, cy + 5, 7.5, 5, "#FFF6EE" if d < 0 else "#E9E6EE", mono=False, role="LIGHT"))
        s += eyes(cx, cy, dx=5, dy=-1.5, r=1.6)
        s.append(heart(cx, cy + 3.2, 3.2, "#E88A9A", mono=False, role="DETAIL"))
        # усы: по две тонкие полоски с каждой стороны
        for sy in (3.5, 6):
            s.append(rrect(cx - 12.5, cy + sy - 0.4, 4.8, 0.9, 0.45, INK, mono=False, role="DETAIL"))
            s.append(rrect(cx + 7.7, cy + sy - 0.4, 4.8, 0.9, 0.45, INK, mono=False, role="DETAIL"))
        s += blush(cx, cy, dx=8.5, dy=1.5, r=1.9)
    s.append(heart(54, 36, 11, HEART))
    return IconSpec("cats", "DuoIconCats", "Два котика", "#F3E9EE", s)


def ducks() -> IconSpec:
    s = []
    for cx, d in ((40, 1), (68, -1)):
        cy = 58
        s.append(ellipse(cx - d * 1.5, cy + 7, 11, 7.5, "#F7C948"))
        s.append(ellipse(cx - d * 4, cy + 7.5, 5.5, 3.2, "#F9DA79", rot=-20 * d, mono=False, role="LIGHT"))
        s.append(circle(cx + d * 5, cy - 4, 7.2, "#F7C948"))
        s.append(poly([(cx + d * 11, cy - 5.5), (cx + d * 16.5, cy - 3.2), (cx + d * 11, cy - 1)], "#F08A3C", mono=False, role="DETAIL"))
        s.append(circle(cx + d * 7, cy - 6, 1.4, INK, mono=False, role="DETAIL"))
        s.append(circle(cx + d * 8, cy - 1.5, 1.8, "#F4B4B4", mono=False, role="LIGHT"))
    s.append(heart(54, 40, 10, HEART))
    return IconSpec("ducks", "DuoIconDucks", "Уточки", "#DDEFF7", s)


def bears() -> IconSpec:
    s = []
    for cx, col, inner in ((41, "#8C5E4A", "#D9A98A"), (67, "#B98A66", "#E9CDB0")):
        cy, r = 59, 12
        s += [circle(cx - 9, cy - 9, 4.6, col), circle(cx + 9, cy - 9, 4.6, col)]
        s += [circle(cx - 9, cy - 9, 2.4, inner, mono=False, role="LIGHT"), circle(cx + 9, cy - 9, 2.4, inner, mono=False, role="LIGHT")]
        s.append(circle(cx, cy, r, col))
        s.append(ellipse(cx, cy + 4.5, 6, 4.5, "#EBD3BE", mono=False, role="LIGHT"))
        s.append(ellipse(cx, cy + 2.8, 2.3, 1.7, INK, mono=False, role="DETAIL"))
        s += eyes(cx, cy, dx=4.5, dy=-2.0, r=1.4)
    s.append(heart(54, 37, 11, HEART))
    return IconSpec("bears", "DuoIconBears", "Мишки", "#F3E4CF", s)


def foxes() -> IconSpec:
    s = []
    for cx, d in ((41, 1), (67, -1)):
        cy, r = 59, 12
        s += [ear(cx, cy, r, 130, 10, 14, "#E8884A"), ear(cx, cy, r, 50, 10, 14, "#E8884A")]
        s += [ear(cx, cy, r, 130, 6.5, 7, "#FFD4B8", mono=False, role="LIGHT"), ear(cx, cy, r, 50, 6.5, 7, "#FFD4B8", mono=False, role="LIGHT")]
        s.append(circle(cx, cy, r, "#E8884A"))
        s.append(ellipse(cx, cy + 5.5, 8.5, 6, "#FFF7F0", mono=False, role="LIGHT"))
        s.append(ellipse(cx, cy + 5, 2.4, 1.8, INK, mono=False, role="DETAIL"))
        s += eyes(cx, cy, dx=4.6, dy=-1.5, r=1.4)
    s.append(heart(54, 37, 11, HEART))
    return IconSpec("foxes", "DuoIconFoxes", "Лисички", "#FFF1E3", s)


def penguins() -> IconSpec:
    s = []
    for cx, d in ((41, 1), (67, -1)):
        cy = 58
        s.append(ellipse(cx, cy + 2, 11, 14.5, "#2F3542"))
        s.append(ellipse(cx, cy + 5.5, 7.5, 10, "#F5F7FA", mono=False, role="LIGHT"))
        s.append(ellipse(cx - d * 10.5, cy + 3, 2.6, 7, "#2F3542", rot=15 * d))
        for ex in (cx - 4, cx + 4):
            s.append(circle(ex, cy - 6, 2.2, "#F5F7FA", mono=False, role="LIGHT"))
            s.append(circle(ex + 0.4 * d, cy - 6, 1.1, INK, mono=False, role="DETAIL"))
        s.append(poly([(cx - 2.5, cy - 2.5), (cx + 2.5, cy - 2.5), (cx, cy + 0.5)], "#F4A23C", mono=False, role="DETAIL"))
        s += [ellipse(cx - 4, cy + 17, 3.2, 1.6, "#F4A23C", mono=False, role="DETAIL"), ellipse(cx + 4, cy + 17, 3.2, 1.6, "#F4A23C", mono=False, role="DETAIL")]
        s += blush(cx, cy, dx=7.5, dy=-1.5, r=1.7)
    s.append(heart(54, 38, 10, HEART))
    return IconSpec("penguins", "DuoIconPenguins", "Пингвины", "#DCEAF5", s)


def bunnies() -> IconSpec:
    s = []
    for cx, col, d in ((41, "#D9C7E8", 1), (67, "#BFE3D1", -1)):
        cy, r = 61, 11
        for ex, rot in ((cx - 5, -12), (cx + 5, 12)):
            s.append(ellipse(ex, cy - 16, 3.4, 9.5, col, rot=rot))
            s.append(ellipse(ex, cy - 15.5, 1.6, 6.5, "#F4B4C4", rot=rot, mono=False, role="LIGHT"))
        s.append(circle(cx, cy, r, col))
        s += eyes(cx, cy, dx=4.3, dy=-1.5, r=1.4)
        s.append(ellipse(cx, cy + 2.5, 1.8, 1.3, "#E88A9A", mono=False, role="DETAIL"))
        s += blush(cx, cy, dx=7, dy=2.5, r=1.8)
    s.append(heart(54, 36, 10, HEART))
    return IconSpec("bunnies", "DuoIconBunnies", "Зайчики", "#EFE7F7", s)


def otters() -> IconSpec:
    s = []
    for cx, d in ((42, 1), (66, -1)):
        cy = 58
        s += [circle(cx - 7, cy - 11, 2.8, "#8B5E3C"), circle(cx + 7, cy - 11, 2.8, "#8B5E3C")]
        s.append(ellipse(cx, cy + 4, 9.5, 13.5, "#8B5E3C"))
        s.append(ellipse(cx, cy - 3, 6.5, 5.5, "#D8B48E", mono=False, role="LIGHT"))
        s.append(ellipse(cx, cy + 10, 5, 6.5, "#D8B48E", mono=False, role="LIGHT"))
        s += eyes(cx, cy, dx=3.8, dy=-5.0, r=1.3)
        s.append(ellipse(cx, cy - 1.5, 2.2, 1.6, INK, mono=False, role="DETAIL"))
        # лапка, тянущаяся к партнёру
        s.append(circle(cx + d * 11.5, cy + 6, 2.8, "#8B5E3C"))
    s.append(heart(54, 35, 10, HEART))
    for bx, by, br in ((29, 72, 1.4), (80, 46, 1.2), (77, 70, 1.6)):
        s.append(circle(bx, by, br, "#9FD2CC", mono=False, role="LIGHT"))
    return IconSpec("otters", "DuoIconOtters", "Выдры", "#D7EEEA", s)


def whales() -> IconSpec:
    s = []
    for cx, col, d in ((40, "#4A78B5", 1), (68, "#6FA0D8", -1)):
        cy = 60
        tail_x = cx - d * 12
        s.append(poly([(tail_x, cy + 1), (tail_x - d * 7, cy - 6), (tail_x - d * 3, cy + 1), (tail_x - d * 7, cy + 8)], col))
        s.append(ellipse(cx, cy + 2, 12.5, 8.5, col))
        s.append(ellipse(cx + d * 1, cy + 6, 9, 3.6, "#DCEBFA", mono=False, role="LIGHT"))
        s.append(circle(cx + d * 7.5, cy - 0.5, 1.4, INK, mono=False, role="DETAIL"))
        s.append(circle(cx + d * 9.5, cy + 2.5, 1.5, "#F4B4B4", mono=False, role="LIGHT"))
        for i, (ox, oy, orr) in enumerate(((0, -9, 1.3), (-2.5, -12.5, 1.1), (2.5, -12.5, 1.1))):
            s.append(circle(cx + d * 2 + ox, cy + oy, orr, "#9CC3EA", mono=False, role="LIGHT"))
    s.append(heart(54, 42, 10, HEART))
    return IconSpec("whales", "DuoIconWhales", "Киты", "#DCE8F7", s)


def birds() -> IconSpec:
    s = []
    s.append(rrect(24, 70.5, 60, 2.6, 1.3, "#8C5E4A"))
    for cx, col, wing, d in ((41, "#E58F6B", "#F2B596", 1), (67, "#7FB3D5", "#A9CFE8", -1)):
        cy = 59
        s.append(poly([(cx - d * 7, cy + 2), (cx - d * 15, cy - 2), (cx - d * 14, cy + 6)], col))
        s.append(circle(cx, cy, 10, col))
        s.append(ellipse(cx - d * 3, cy + 3, 5.5, 3.5, wing, rot=25 * d, mono=False, role="LIGHT"))
        s.append(poly([(cx + d * 9, cy - 2.5), (cx + d * 14.5, cy), (cx + d * 9, cy + 2.5)], "#F08A3C", mono=False, role="DETAIL"))
        s.append(circle(cx + d * 4, cy - 3.5, 1.4, INK, mono=False, role="DETAIL"))
        for lx in (cx - 2.5, cx + 2.5):
            s.append(rrect(lx - 0.7, cy + 9.5, 1.4, 4, 0.7, "#8C5E4A"))
    s.append(heart(54, 38, 10, HEART))
    return IconSpec("birds", "DuoIconBirds", "Птички", "#EAF4FF", s)


def hedgehogs() -> IconSpec:
    s = []
    for cx, d in ((41, 1), (67, -1)):
        cy = 61
        # спинка с иголками: зубчатый полукруг
        pts = [(cx - 11, cy + 7)]
        n = 9
        for i in range(n + 1):
            a = math.pi - i * math.pi / n
            rr = 13 if i % 2 == 0 else 9.5
            pts.append((cx + rr * math.cos(a), cy + 2 - rr * math.sin(a)))
        pts.append((cx + 11, cy + 7))
        s.append(poly(pts, "#6B4F3A"))
        s.append(ellipse(cx, cy + 4, 11, 5.5, "#6B4F3A"))
        s.append(ellipse(cx + d * 7, cy + 3, 8, 5, "#E7CBA9", rot=-12 * d, mono=False, role="LIGHT"))
        s.append(circle(cx + d * 14.5, cy + 4.5, 1.9, INK, mono=False, role="DETAIL"))
        s.append(circle(cx + d * 7, cy + 1, 1.3, INK, mono=False, role="DETAIL"))
        s += [ellipse(cx - 4, cy + 10, 2.6, 1.4, "#4E3A2B", mono=False, role="DETAIL"), ellipse(cx + 4, cy + 10, 2.6, 1.4, "#4E3A2B", mono=False, role="DETAIL")]
    s.append(heart(54, 39, 10, HEART))
    return IconSpec("hedgehogs", "DuoIconHedgehogs", "Ёжики", "#EDE8DA", s)


def coffee() -> IconSpec:
    s = []
    for cx, col, d in ((41, "#8C5E4A", 1), (67, "#C9825B", -1)):
        y = 54
        s.append(ellipse(cx, y + 18, 12, 2.6, "#E4CBB8", mono=False, role="LIGHT"))
        s.append(ring(cx + d * 8.5, y + 7, 5.2, 2.8, col))
        s.append(rrect(cx - 8.5, y, 17, 16, 4, col))
        s.append(ellipse(cx, y + 1.5, 6.5, 2, "#F6E6D9", mono=False, role="LIGHT"))
        s.append(ellipse(cx, y + 1.5, 4.5, 1.2, "#5A3A2C", mono=False, role="DETAIL"))
        for i in range(3):
            s.append(circle(cx - 3 + i * 3, y - 6 - (i % 2) * 2.5, 1.1, "#D8B9A6", mono=False, role="LIGHT"))
    s.append(heart(54, 40, 10, HEART))
    return IconSpec("coffee", "DuoIconCoffee", "Кофе на двоих", "#F3E5D7", s)


def moon() -> IconSpec:
    s = [crescent(46, 56, 15, 6, 13, "#FFD66B")]
    s.append(star(70, 43, 6.5, 2.8, "#FFE9A8"))
    s.append(star(76, 60, 3, 1.3, "#FFE9A8"))
    s.append(circle(60, 36, 1.2, "#FFE9A8", mono=False, role="LIGHT"))
    s.append(circle(32, 42, 1, "#FFE9A8", mono=False, role="LIGHT"))
    s.append(circle(70, 72, 1.3, "#FFE9A8", mono=False, role="LIGHT"))
    s.append(heart(66, 70, 7.5, "#FF7A7A"))
    return IconSpec("moon", "DuoIconMoon", "Лунная ночь", "#1B1A24", s, mono_bg_dark=True)


# ------------------------------------------------------------------ пак 2 (0.6.2)


def frogs() -> IconSpec:
    s = []
    for cx, col, d in ((41, "#7CBF6A", 1), (67, "#A3CF7A", -1)):
        cy = 61
        # глаза-«шарики» сверху головы
        for ex in (cx - 6.5, cx + 6.5):
            s.append(circle(ex, cy - 9.5, 4.6, col))
            s.append(circle(ex, cy - 9.5, 2.6, "#FFFFFF", mono=False, role="LIGHT"))
            s.append(circle(ex + 0.6 * d, cy - 9.2, 1.3, INK, mono=False, role="DETAIL"))
        s.append(ellipse(cx, cy, 13, 10.5, col))
        s.append(ellipse(cx, cy + 4, 8.5, 4.5, "#D8EFC2", mono=False, role="LIGHT"))
        # улыбка — тонкая дуга из прямоугольничков
        s.append(rrect(cx - 4.5, cy + 2.6, 9, 1.1, 0.55, INK, mono=False, role="DETAIL"))
        s += blush(cx, cy, dx=9, dy=1.5, r=1.8)
    s.append(heart(54, 38, 10, HEART))
    return IconSpec("frogs", "DuoIconFrogs", "Лягушата", "#E3F2DC", s)


def pandas() -> IconSpec:
    s = []
    for cx, d in ((41, 1), (67, -1)):
        cy, r = 59, 12
        s += [circle(cx - 9, cy - 9, 4.4, INK), circle(cx + 9, cy - 9, 4.4, INK)]
        s.append(circle(cx, cy, r, "#FFFFFF"))
        s.append(ellipse(cx - 4.6, cy - 1.5, 3.4, 4.2, INK, rot=-20, mono=False, role="DETAIL"))
        s.append(ellipse(cx + 4.6, cy - 1.5, 3.4, 4.2, INK, rot=20, mono=False, role="DETAIL"))
        s += [circle(cx - 4.2, cy - 2.2, 1.1, "#FFFFFF", mono=False, role="LIGHT"), circle(cx + 4.2, cy - 2.2, 1.1, "#FFFFFF", mono=False, role="LIGHT")]
        s.append(ellipse(cx, cy + 4, 2.2, 1.6, INK, mono=False, role="DETAIL"))
        s += blush(cx, cy, dx=8.5, dy=3, r=1.7)
    s.append(heart(54, 37, 11, HEART))
    return IconSpec("pandas", "DuoIconPandas", "Панды", "#EEF0F2", s)


def koalas() -> IconSpec:
    s = []
    for cx, col, d in ((41, "#9AA3AD", 1), (67, "#B4BCC4", -1)):
        cy, r = 59, 11.5
        for ex in (cx - 11, cx + 11):
            s.append(circle(ex, cy - 4, 6.2, col))
            s.append(circle(ex, cy - 4, 3.6, "#F2C4CC", mono=False, role="LIGHT"))
        s.append(circle(cx, cy, r, col))
        s.append(ellipse(cx, cy + 2.5, 3.6, 4.6, "#3C3A44", mono=False, role="DETAIL"))
        s += eyes(cx, cy, dx=5, dy=-3, r=1.3)
        s += blush(cx, cy, dx=8, dy=3.5, r=1.6)
    s.append(heart(54, 36, 10, HEART))
    return IconSpec("koalas", "DuoIconKoalas", "Коалы", "#E8ECEF", s)


def mice() -> IconSpec:
    s = []
    for cx, col, d in ((41, "#B7B3C4", 1), (67, "#D8C9B8", -1)):
        cy, r = 61, 10.5
        for ex in (cx - 8.5, cx + 8.5):
            s.append(circle(ex, cy - 9, 6, col))
            s.append(circle(ex, cy - 9, 3.6, "#F4B4C4", mono=False, role="LIGHT"))
        s.append(ellipse(cx, cy, 11.5, r, col))
        s += eyes(cx, cy, dx=4.2, dy=-1.5, r=1.3)
        s.append(circle(cx, cy + 4.2, 1.7, "#E88A9A", mono=False, role="DETAIL"))
        for sy in (3.6, 5.8):
            s.append(rrect(cx - 11.5, cy + sy - 0.4, 5, 0.9, 0.45, INK, mono=False, role="DETAIL"))
            s.append(rrect(cx + 6.5, cy + sy - 0.4, 5, 0.9, 0.45, INK, mono=False, role="DETAIL"))
    s.append(heart(54, 37, 10, HEART))
    return IconSpec("mice", "DuoIconMice", "Мышки", "#F2EAF0", s)


def sheep() -> IconSpec:
    s = []
    for cx, wool, d in ((41, "#FFFFFF", 1), (67, "#F4E6D2", -1)):
        cy = 60
        # облачко шерсти из кружков вокруг головы
        for i in range(8):
            a = math.radians(i * 45 + 22.5)
            s.append(circle(cx + 9.5 * math.cos(a), cy + 8.5 * math.sin(a), 5.2, wool))
        s.append(circle(cx, cy, 9.5, wool))
        # мордочка
        s.append(ellipse(cx, cy + 2, 6.5, 7.5, "#4A4048", mono=False, role="DETAIL"))
        s += [ellipse(cx - 7.5, cy + 2, 3, 1.8, "#4A4048", rot=20, mono=False, role="DETAIL"), ellipse(cx + 7.5, cy + 2, 3, 1.8, "#4A4048", rot=-20, mono=False, role="DETAIL")]
        s += eyes(cx, cy, dx=2.6, dy=0.5, r=1.1, fill="#FFFFFF")
        s += blush(cx, cy, dx=4.6, dy=4.5, r=1.3)
    s.append(heart(54, 37, 10, HEART))
    return IconSpec("sheep", "DuoIconSheep", "Овечки", "#EAF1E6", s)


def owls() -> IconSpec:
    s = []
    for cx, col, belly, d in ((41, "#8C6A4F", "#E9CDB0", 1), (67, "#A98566", "#F3E0CB", -1)):
        cy = 60
        s += [ear(cx, cy - 2, 12, 125, 5, 10, col), ear(cx, cy - 2, 12, 55, 5, 10, col)]
        s.append(ellipse(cx, cy + 1, 12, 14, col))
        s.append(ellipse(cx, cy + 7, 7, 7, belly, mono=False, role="LIGHT"))
        s.append(ellipse(cx - d * 11, cy + 4, 3, 8, col, rot=12 * d))
        for ex in (cx - 4.6, cx + 4.6):
            s.append(circle(ex, cy - 3, 4, "#FFFFFF", mono=False, role="LIGHT"))
            s.append(circle(ex + 0.5 * d, cy - 3, 1.9, INK, mono=False, role="DETAIL"))
        s.append(poly([(cx - 1.8, cy + 1), (cx + 1.8, cy + 1), (cx, cy + 4)], "#F4A23C", mono=False, role="DETAIL"))
    s.append(heart(54, 38, 10, HEART))
    s.append(star(27, 44, 2.6, 1.1, "#FFE9A8", mono=False, role="LIGHT"))
    s.append(star(82, 48, 2.2, 1.0, "#FFE9A8", mono=False, role="LIGHT"))
    return IconSpec("owls", "DuoIconOwls", "Совы", "#F1E7DA", s)


def snowmen() -> IconSpec:
    s = []
    for cx, scarf, d in ((41, "#E0585B", 1), (67, "#4A90A4", -1)):
        cy = 62
        s.append(circle(cx, cy + 6, 10.5, "#FFFFFF"))
        s.append(circle(cx, cy - 7, 7.5, "#FFFFFF"))
        s.append(rrect(cx - 7.5, cy - 1.5, 15, 3.2, 1.6, scarf, mono=False, role="ACCENT"))
        s.append(rrect(cx + d * 2, cy + 0.5, 3, 6, 1.5, scarf, mono=False, role="ACCENT"))
        s += eyes(cx, cy - 7, dx=2.6, dy=-1, r=1.0)
        s.append(poly([(cx + 1, cy - 5.5), (cx + 6.5, cy - 4.5), (cx + 1, cy - 3.5)], "#F08A3C", mono=False, role="DETAIL"))
        for by in (3, 7.5, 12):
            s.append(circle(cx, cy + by, 1.0, INK, mono=False, role="DETAIL"))
        # шапка
        s.append(rrect(cx - 7, cy - 14, 14, 2.2, 1.1, "#4A4048"))
        s.append(rrect(cx - 4.5, cy - 20, 9, 6.5, 1.5, "#4A4048"))
    s.append(heart(54, 40, 9, HEART))
    for bx, by, br in ((28, 42, 1.2), (80, 38, 1.5), (84, 70, 1.1), (24, 70, 1.3)):
        s.append(circle(bx, by, br, "#FFFFFF", mono=False, role="LIGHT"))
    return IconSpec("snowmen", "DuoIconSnowmen", "Снеговики", "#DCEBF7", s)


def hearts() -> IconSpec:
    s = [heart(46, 55, 24, "#E0585B", role="BODY"), heart(63, 60, 20, "#F2A0A6", role="BODY")]
    s.append(heart(63, 60, 11, "#FFFFFF", mono=False, role="LIGHT"))
    s.append(circle(40, 48, 2.2, "#FFFFFF", mono=False, role="LIGHT"))
    s.append(star(76, 42, 3.2, 1.4, "#FFD66B", mono=False, role="LIGHT"))
    s.append(star(31, 70, 2.4, 1.0, "#FFD66B", mono=False, role="LIGHT"))
    return IconSpec("hearts", "DuoIconHearts", "Два сердца", "#FBE4E6", s)


def cacti() -> IconSpec:
    s = []
    for cx, pot, d in ((41, "#D98B5F", 1), (67, "#C9825B", -1)):
        cy = 58
        s.append(rrect(cx - 8, cy + 10, 16, 3.5, 1.2, pot))
        s.append(poly([(cx - 6.5, cy + 13.5), (cx + 6.5, cy + 13.5), (cx + 5, cy + 22), (cx - 5, cy + 22)], pot))
        s.append(rrect(cx - 4.5, cy - 12, 9, 24, 4.5, "#6FAF72"))
        s.append(rrect(cx + d * 5, cy - 4, 4, 9, 2, "#6FAF72"))
        s.append(rrect(cx + d * 5 - (2 if d < 0 else 0) + (0 if d > 0 else 0), cy + 1.5, (7 if d > 0 else 7), 3.6, 1.8, "#6FAF72"))
        for ly in (-7, -1, 5):
            s.append(rrect(cx - 0.6, cy + ly, 1.2, 3, 0.6, "#4E8B52", mono=False, role="DETAIL"))
        s.append(circle(cx, cy - 12.5, 3, "#F4A0B5" if d > 0 else "#FFD66B", mono=False, role="ACCENT"))
    s.append(heart(54, 38, 9, HEART))
    return IconSpec("cacti", "DuoIconCacti", "Кактусы", "#EEF3E4", s)


def donuts() -> IconSpec:
    s = []
    for cx, glaze, d in ((41, "#F4A0B5", 1), (67, "#8C5E4A", -1)):
        cy = 60
        s.append(ring(cx, cy, 13, 4.5, "#E9B98A"))
        s.append(ring(cx, cy - 1, 12, 4.8, glaze, mono=False, role="LIGHT"))
        for i, (ox, oy, rot) in enumerate(((-6, -5, 30), (5, -7, -20), (8, 2, 60), (-7, 4, -45), (0, 7.5, 15), (-1, -8.5, 80))):
            cols = ("#FFFFFF", "#FFD66B", "#7FB3D5", "#E0585B")
            s.append(rrect(cx + ox - 1.6, cy + oy - 0.6, 3.2, 1.2, 0.6, cols[i % 4], mono=False, role="DETAIL"))
    s.append(heart(54, 36, 9, HEART))
    return IconSpec("donuts", "DuoIconDonuts", "Пончики", "#FBEBD9", s)


ICONS = [cats, ducks, bears, foxes, penguins, bunnies, otters, whales, birds, hedgehogs, coffee, moon,
         frogs, pandas, koalas, mice, sheep, owls, snowmen, hearts, cacti, donuts]

# ------------------------------------------------------------------ вывод


def xml_vector(shapes: list[Shape], mono: bool, comment: str) -> str:
    out = ['<?xml version="1.0" encoding="utf-8"?>', f"<!-- {comment} (сгенерировано tools/gen_icons.py) -->",
           '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
           '    android:width="108dp" android:height="108dp"',
           '    android:viewportWidth="108" android:viewportHeight="108">']
    for sh in shapes:
        if mono and not sh.mono:
            continue
        fill = "#FFFFFF" if mono else sh.fill
        extra = ' android:fillType="evenOdd"' if sh.even_odd else ""
        out.append(f'    <path android:fillColor="{fill}"{extra} android:pathData="{sh.d}" />')
    out.append("</vector>")
    return "\n".join(out) + "\n"


def render_png(spec: IconSpec, size=256, mono=False) -> Image.Image:
    S = 8
    big = 108 * S
    bg = ("#1B1A24" if spec.mono_bg_dark or mono else spec.bg)
    if mono:
        bg = "#6B6B6B"
    img = Image.new("RGB", (big, big), bg)
    d = ImageDraw.Draw(img)
    for sh in spec.shapes:
        if mono and not sh.mono:
            continue
        col = "#FFFFFF" if mono else sh.fill
        if sh.even_odd and len(sh.polys) == 2:
            d.polygon([(x * S, y * S) for x, y in sh.polys[0]], fill=col)
            d.polygon([(x * S, y * S) for x, y in sh.polys[1]], fill=bg)
            continue
        for pg in sh.polys:
            if len(pg) >= 3:
                d.polygon([(x * S, y * S) for x, y in pg], fill=col)
    # видимая область лаунчера: центральные 72 из 108, скругление ~ squircle
    crop = img.crop((18 * S, 18 * S, 90 * S, 90 * S))
    mask = Image.new("L", crop.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, crop.size[0] - 1, crop.size[1] - 1], radius=int(crop.size[0] * 0.28), fill=255)
    out = Image.new("RGBA", crop.size, (0, 0, 0, 0))
    out.paste(crop, (0, 0), mask)
    return out.resize((size, size), Image.LANCZOS)


def kotlin_figures(specs: list[IconSpec]) -> str:
    lines = ["package app.duo.home.core.theme", "",
             "/**", " * Фигуры «зверо-иконок» (pathData в координатах 108×108) для фоновых узоров и превью.",
             " * Файл сгенерирован tools/gen_icons.py — не редактировать вручную.", " */",
             "enum class FigureRole { BODY, LIGHT, DETAIL, ACCENT }", "",
             "data class FigureShape(val pathData: String, val role: FigureRole, val evenOdd: Boolean = false)", "",
             "object AnimalFigures {"]
    for sp in specs:
        lines.append(f"    val {sp.key.upper()}: List<FigureShape> = listOf(")
        for sh in sp.shapes:
            eo = ", evenOdd = true" if sh.even_odd else ""
            lines.append(f'        FigureShape("{sh.d}", FigureRole.{sh.role}{eo}),')
        lines.append("    )")
        lines.append("")
    lines.append("    fun byKey(key: String): List<FigureShape>? = when (key) {")
    for sp in specs:
        lines.append(f'        "{sp.key}" -> {sp.key.upper()}')
    lines.append("        else -> null")
    lines.append("    }")
    lines.append("}")
    return "\n".join(lines) + "\n"


def main():
    specs = [f() for f in ICONS]
    os.makedirs(os.path.join(DOCS, "pack"), exist_ok=True)
    colors = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- Фоны adaptive-иконок пака (сгенерировано tools/gen_icons.py) -->", "<resources>"]
    for sp in specs:
        with open(os.path.join(RES, "drawable", f"ic_fg_{sp.key}.xml"), "w") as f:
            f.write(xml_vector(sp.shapes, False, f"{sp.alias}: {sp.title}"))
        with open(os.path.join(RES, "drawable", f"ic_mono_{sp.key}.xml"), "w") as f:
            f.write(xml_vector(sp.shapes, True, f"{sp.alias}: monochrome"))
        with open(os.path.join(RES, "mipmap-anydpi-v26", f"ic_launcher_{sp.key}.xml"), "w") as f:
            f.write('<?xml version="1.0" encoding="utf-8"?>\n'
                    '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                    f'    <background android:drawable="@color/ic_{sp.key}_bg" />\n'
                    f'    <foreground android:drawable="@drawable/ic_fg_{sp.key}" />\n'
                    f'    <monochrome android:drawable="@drawable/ic_mono_{sp.key}" />\n'
                    '</adaptive-icon>\n')
        colors.append(f'    <color name="ic_{sp.key}_bg">{sp.bg}</color>')
        render_png(sp).save(os.path.join(DOCS, "pack", f"{sp.key}.png"))
        render_png(sp, mono=True).save(os.path.join(DOCS, "pack", f"{sp.key}_mono.png"))
    colors.append("</resources>")
    with open(os.path.join(RES, "values", "ic_pack_colors.xml"), "w") as f:
        f.write("\n".join(colors) + "\n")
    with open(KT_OUT, "w") as f:
        f.write(kotlin_figures(specs))

    # Контактный лист
    cell, pad = 200, 18
    cols = 4
    rows = math.ceil(len(specs) / cols)
    sheet = Image.new("RGB", (cols * (cell + pad) + pad, rows * (cell + pad + 28) + pad), (240, 236, 230))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 15)
    except Exception:
        font = ImageFont.load_default()
    for i, sp in enumerate(specs):
        x = pad + (i % cols) * (cell + pad)
        y = pad + (i // cols) * (cell + pad + 28)
        icon = render_png(sp, cell)
        sheet.paste(icon, (x, y), icon)
        draw.text((x + 4, y + cell + 4), sp.title, fill=(60, 50, 45), font=font)
    sheet.save(os.path.join(DOCS, "icons_pack_sheet.png"))
    # лист monochrome
    sheet2 = Image.new("RGB", (cols * (cell // 2 + pad) + pad, rows * (cell // 2 + pad) + pad), (107, 107, 107))
    for i, sp in enumerate(specs):
        x = pad + (i % cols) * (cell // 2 + pad)
        y = pad + (i // cols) * (cell // 2 + pad)
        icon = render_png(sp, cell // 2, mono=True)
        sheet2.paste(icon, (x, y), icon)
    sheet2.save(os.path.join(DOCS, "icons_pack_mono_sheet.png"))
    print("OK:", ", ".join(sp.key for sp in specs))


if __name__ == "__main__":
    sys.exit(main())
