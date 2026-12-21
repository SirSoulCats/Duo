#!/usr/bin/env python3
"""
Генератор единого логотипа Duo («две фигуры + красная точка») и функциональных
иконок в стиле Nothing OS 5 (светлый диск, чёрный глиф, ровно одна красная точка).

Пишет:
  • res/drawable/ic_fg_{light,dark,nothing,cozy}.xml — базовые foreground (108 dp);
  • res/drawable/ic_mono.xml, ic_mono_cozy.xml      — монохромные слои (белые);
  • res/drawable/ic_feat_<key>.xml ×12               — функциональные иконки;
  • docs/design/concept_icon_{light,dark,nothing,cozy}.png — плитки для README;
  • docs/design/icons_sheet.png       — лист 4 базовых иконок (№01–04);
  • docs/design/icons_feat_sheet.png  — лист 12 функциональных (№27–38).

Зверо-пак не трогает: его владелец — tools/gen_icons.py.
Запуск: python3 tools/gen_nothing_icons.py   (нужен Pillow)
"""
from __future__ import annotations

import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from PIL import Image, ImageDraw, ImageFont

import gen_icons as g
from gen_icons import IconSpec, PathBuilder, Shape, circle, poly, render_png, ring

ROOT = g.ROOT
RES = g.RES
DOCS = g.DOCS
DRAW = os.path.join(RES, "drawable")

FONT_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
INK = "#000000"
DISC = "#FFFFFF"
DOT = "#D71921"  # NothingRed из DuoTheme
SHEET_GRAY = "#E9E9E9"

ATTR = "сгенерировано tools/gen_nothing_icons.py"


# ------------------------------------------------------------------ вектор


def xml_vector(shapes: list[Shape], comment: str) -> str:
    """Локальная копия gen_icons.xml_vector со своей атрибуцией (без фильтра mono)."""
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


def rrot(cx, cy, w, h, r, deg, fill, mono=True, role="BODY") -> Shape:
    """Скруглённый прямоугольник, повёрнутый на deg (вокруг центра)."""
    x0, y0, x1, y1 = cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2
    r = min(r, w / 2, h / 2)
    k = 6
    pts = []
    for ccx, ccy, a0 in ((x1 - r, y0 + r, -90), (x1 - r, y1 - r, 0),
                         (x0 + r, y1 - r, 90), (x0 + r, y0 + r, 180)):
        for i in range(k + 1):
            a = math.radians(a0 + 90.0 * i / k)
            pts.append((ccx + r * math.cos(a), ccy + r * math.sin(a)))
    if deg:
        pts = [g._rot(px, py, cx, cy, deg) for px, py in pts]
    return poly(pts, fill, mono, role)


def thick_segment(p0, p1, w, fill, ext=1.0) -> Shape:
    """Капсула вдоль отрезка — «толстая линия» для плашечного стиля."""
    (x0, y0), (x1, y1) = p0, p1
    dx, dy = x1 - x0, y1 - y0
    length = math.hypot(dx, dy)
    ux, uy = dx / length, dy / length
    a = (x0 - ux * ext, y0 - uy * ext)
    b = (x1 + ux * ext, y1 + uy * ext)
    cx, cy = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
    ang = math.degrees(math.atan2(b[1] - a[1], b[0] - a[0]))
    return rrot(cx, cy, math.hypot(b[0] - a[0], b[1] - a[1]), w, w / 2, ang, fill)


# ------------------------------------------------------- знак «две фигуры»

def _person_body(mirror, fill) -> Shape:
    """Тело фигуры: плоские плечи-арки, бока, дно с вырезом «ног» (r=4)."""
    def P(x, y):
        return mirror(x, y)

    pb = PathBuilder()
    pb.M(*P(34, 46))                       # верх левого плеча (скрыт головой)
    pb.C(*P(31, 46), *P(29, 57), *P(29, 60))   # вылет бока влево-вниз
    pb.L(*P(29, 72))
    pb.C(*P(29, 74.5), *P(31, 76), *P(33.5, 76))  # нижний левый угол
    pb.L(*P(37.8, 76))
    pb.L(*P(37.8, 69))                     # вырез «ног» вверх
    pb.C(*P(37.8, 66.5), *P(39.5, 65), *P(42, 65))
    pb.C(*P(44.5, 65), *P(46.2, 66.5), *P(46.2, 69))
    pb.L(*P(46.2, 76))
    pb.L(*P(51, 76))
    pb.C(*P(53.5, 76), *P(55, 74.5), *P(55, 72))  # нижний правый угол
    pb.L(*P(55, 60))
    pb.C(*P(55, 53), *P(53, 46), *P(50, 46))      # вылет бока вправо-вверх
    pb.L(*P(34, 46))
    pb.Z()
    return pb.build(fill)


def duo_shapes(left_fill, right_fill, dot_fill, disc=None) -> list[Shape]:
    """Знак Duo: две фигуры + одна красная точка. disc — белый диск (№03)."""
    shapes: list[Shape] = []
    if disc:
        shapes.append(circle(54, 54, 36, disc))
    ident = lambda x, y: (x, y)            # noqa: E731 — левая фигура
    mirr = lambda x, y: (108 - x, y)       # noqa: E731 — правая (зеркало)
    shapes.append(_person_body(ident, left_fill))
    shapes.append(circle(42, 41, 10.5, left_fill))
    shapes.append(_person_body(mirr, right_fill))
    shapes.append(circle(66, 41, 10.5, right_fill))
    shapes.append(circle(54, 27, 4.5, dot_fill))
    return shapes


# ------------------------------------------------- функциональные иконки №27–38

def f_tasks() -> list[Shape]:
    s: list[Shape] = [rrot(52, 60, 42, 42, 10, 0, INK)]
    s.append(thick_segment((40, 61), (49, 70), 7, DISC))   # галочка
    s.append(thick_segment((49, 70), (65, 52), 7, DISC))
    return s


def f_shopping() -> list[Shape]:
    pb = PathBuilder()                                  # ручка корзины (дуга)
    pb.M(39, 59)
    pb.C(39, 51.82, 44.82, 46, 52, 46)
    pb.C(59.18, 46, 65, 51.82, 65, 59)
    pb.L(60, 59)
    pb.C(60, 54.58, 56.42, 51, 52, 51)
    pb.C(47.58, 51, 44, 54.58, 44, 59)
    pb.Z()
    s = [pb.build(INK)]
    s.append(poly([(37, 58), (67, 58), (62, 81), (42, 81)], INK))  # тело
    for x in (46.5, 52, 57.5):                          # прорези
        s.append(rrot(x, 69, 4.5, 13, 2.25, 0, DISC))
    return s


def f_finance() -> list[Shape]:
    return [rrot(52, 48, 34, 10, 5, 0, INK),
            rrot(52, 61, 36, 10, 5, 0, INK),
            rrot(52, 74, 36, 10, 5, 0, INK)]            # стопка монет


def f_calendar() -> list[Shape]:
    s: list[Shape] = [rrot(52, 62, 42, 40, 8, 0, INK)]
    s.append(rrot(43, 40, 6, 13, 3, 0, INK))            # «ножки» сверху
    s.append(rrot(61, 40, 6, 13, 3, 0, INK))
    for x in (44, 52, 60):                              # сетка точек
        for y in (57, 69):
            s.append(circle(x, y, 3.5, DISC))
    return s


def f_home() -> list[Shape]:
    return [poly([(52, 34), (78, 56), (26, 56)], INK),          # крыша
            rrot(52, 68, 40, 26, 4, 0, INK),                     # дом
            rrot(52, 72.5, 13, 17, 6, 0, DISC)]                  # дверь-арка


def f_recipes() -> list[Shape]:
    s: list[Shape] = []
    for x in (39, 44, 49):                              # вилка: зубцы
        s.append(rrot(x, 46, 3.5, 14, 1.75, 0, INK))
    s.append(rrot(44, 54.5, 15, 8, 3, 0, INK))          # основание
    s.append(rrot(44, 69.5, 5, 25, 2.5, 0, INK))        # ручка
    s.append(poly([(61, 64), (61, 47), (65, 38), (69, 47), (69, 64)], INK))  # нож
    s.append(rrot(65, 72, 6, 18, 3, 0, INK))
    return s


def f_care() -> list[Shape]:
    s: list[Shape] = [rrot(52, 58, 48, 16, 8, 45, INK),          # пластырь ×
                      rrot(52, 58, 48, 16, 8, -45, INK)]
    s.append(rrot(52, 58, 16, 16, 3, 0, DISC))                   # подушечка
    for x in (48.5, 55.5):                                       # точки
        for y in (54.5, 61.5):
            s.append(circle(x, y, 1.8, INK))
    return s


def f_parcels() -> list[Shape]:
    s: list[Shape] = [poly([(52, 38), (74, 50), (52, 62), (30, 50)], INK),   # крышка
                      poly([(30, 50), (52, 62), (52, 84), (30, 72)], INK),   # левый борт
                      poly([(74, 50), (52, 62), (52, 84), (74, 72)], INK)]   # правый борт
    s.append(thick_segment((52, 64), (52, 82), 2.5, DISC, ext=1.5))          # швы
    s.append(thick_segment((31.5, 50.9), (51, 61.7), 2.5, DISC, ext=1.5))
    s.append(thick_segment((72.5, 50.9), (53, 61.7), 2.5, DISC, ext=1.5))
    return s


def f_widget() -> list[Shape]:
    return [rrot(42.5, 48, 19, 19, 5, 0, INK), rrot(63.5, 48, 19, 19, 5, 0, INK),
            rrot(42.5, 69, 19, 19, 5, 0, INK), rrot(63.5, 69, 19, 19, 5, 0, INK)]


def f_notes() -> list[Shape]:
    s: list[Shape] = [rrot(52, 60, 38, 46, 6, 0, INK)]           # страница
    s.append(rrot(48, 51, 18, 4, 2, 0, DISC))                    # строки
    s.append(rrot(52, 61, 26, 4, 2, 0, DISC))
    s.append(rrot(46, 71, 14, 4, 2, 0, DISC))
    return s


def f_photos() -> list[Shape]:
    return [rrot(52, 64, 44, 32, 7, 0, INK),                     # корпус
            rrot(44, 44, 14, 10, 3, 0, INK),                     # видоискатель
            circle(52, 64, 11, DISC),                            # объектив
            circle(52, 64, 5.5, INK)]


def f_pair() -> list[Shape]:
    return [ring(45, 60, 16, 9, INK),                            # левое кольцо
            circle(61, 56, 16, DISC),                            # передний план
            ring(61, 56, 16, 9, INK)]                            # правое кольцо


FEATURES = [
    ("tasks", "Задачи", f_tasks),
    ("shopping", "Покупки", f_shopping),
    ("finance", "Финансы", f_finance),
    ("calendar", "Календарь", f_calendar),
    ("home", "Дом", f_home),
    ("recipes", "Рецепты", f_recipes),
    ("care", "Забота", f_care),
    ("parcels", "Посылки", f_parcels),
    ("widget", "Виджет", f_widget),
    ("notes", "Заметки", f_notes),
    ("photos", "Фото", f_photos),
    ("pair", "Пара", f_pair),
]

BASE = [
    ("light", "DuoIconLight", "Светлая", "#FFF4E6",
     duo_shapes("#C9825B", "#7FA37F", "#E0585B"),
     "DuoIconLight: две фигуры (терракота + шалфей) и красная точка"),
    ("dark", "DuoIconDark", "Тёмная", "#1B1A24",
     duo_shapes("#B9A7FF", "#FFB38A", "#FF7A7A"),
     "DuoIconDark: две фигуры (лаванда + персик) и красная точка"),
    ("nothing", "DuoIconNothing", "Nothing", "#FFFFFF",
     duo_shapes(INK, INK, DOT, disc=DISC),
     "DuoIconNothing: белый диск, две чёрные фигуры, красная точка #D71921"),
    ("cozy", "DuoIconCozy", "Уютная", "#F6E3D3",
     duo_shapes("#8C5E4A", "#8C5E4A", "#E0585B"),
     "DuoIconCozy: две фигуры какао и красная точка"),
]


# ------------------------------------------------------------------ превью


def render_feat(shapes, size, bg_hex):
    """Плитка функциональной иконки: полный кадр 108 (диск — часть иконки)."""
    s = 8
    big = 108 * s
    img = Image.new("RGB", (big, big), bg_hex)
    d = ImageDraw.Draw(img)
    for sh in shapes:
        if sh.even_odd and len(sh.polys) == 2:
            d.polygon([(x * s, y * s) for x, y in sh.polys[0]], fill=sh.fill)
            d.polygon([(x * s, y * s) for x, y in sh.polys[1]], fill=bg_hex)
            continue
        for pg in sh.polys:
            if len(pg) >= 3:
                d.polygon([(x * s, y * s) for x, y in pg], fill=sh.fill)
    return img.resize((size, size), Image.LANCZOS)


def _font(sz, bold=True):
    return ImageFont.truetype(FONT_BOLD if bold else FONT_BOLD.replace("-Bold", ""), sz)


def _center_text(d, xy, text, font, fill):
    box = d.textbbox((0, 0), text, font=font)
    d.text((xy[0] - (box[2] - box[0]) / 2, xy[1]), text, font=font, fill=fill)


def base_sheet(tiles):
    """Ряд из 4 плиток базовых иконок с номерами."""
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
    """Сетка 4×3 из функциональных иконок с номерами (№27–38)."""
    pad, gap, sz = 40, 32, 160
    cell_w = sz
    w = pad * 2 + cell_w * 4 + gap * 3
    row_h = sz + 8 + 28
    h = pad * 2 + row_h * 3 + gap * 2
    img = Image.new("RGB", (w, h), SHEET_GRAY)
    d = ImageDraw.Draw(img)
    f = _font(20)
    for i, (tile, label) in enumerate(tiles):
        col, row = i % 4, i // 4
        x = pad + col * (cell_w + gap)
        y = pad + row * (row_h + gap)
        img.paste(tile, (x, y))
        _center_text(d, (x + sz / 2, y + sz + 8), label, f, "#333333")
    return img


# ------------------------------------------------------------------ main


def main():
    written = []

    def emit(name, text):
        path = os.path.join(DRAW, name)
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(text)
        written.append(path)

    # базовые foreground + монохром
    for key, alias, title, bg, shapes, comment in BASE:
        emit(f"ic_fg_{key}.xml", xml_vector(shapes, comment))
    mono = duo_shapes(DISC, DISC, DISC)
    emit("ic_mono.xml", xml_vector(mono, "Моно-слой Duo: две фигуры и точка (белые)"))
    emit("ic_mono_cozy.xml", xml_vector(mono, "Моно-слой Duo (уётный вариант): две фигуры и точка (белые)"))

    # функциональные иконки №27–38
    for i, (key, title, builder) in enumerate(FEATURES):
        shapes = [circle(54, 54, 40, DISC)] + builder() + [circle(74, 28, 4.5, DOT)]
        comment = f'Функциональная иконка Duo «{title}» (№{27 + i}): белый диск, чёрный глиф, красная точка'
        emit(f"ic_feat_{key}.xml", xml_vector(shapes, comment))

    # плитки README (концепты базовых иконок)
    for key, alias, title, bg, shapes, _c in BASE:
        spec = IconSpec(key, alias, title, bg, shapes)
        tile = render_png(spec, size=256)
        path = os.path.join(DOCS, f"concept_icon_{key}.png")
        tile.save(path)
        written.append(path)

    # лист базовых иконок
    tiles = []
    for i, (key, alias, title, bg, shapes, _c) in enumerate(BASE):
        spec = IconSpec(key, alias, title, bg, shapes)
        tiles.append((render_png(spec, size=256), f"№0{i + 1} · {title}"))
    path = os.path.join(DOCS, "icons_sheet.png")
    base_sheet(tiles).save(path)
    written.append(path)

    # лист функциональных иконок
    tiles = []
    for i, (key, title, builder) in enumerate(FEATURES):
        shapes = [circle(54, 54, 40, DISC)] + builder() + [circle(74, 28, 4.5, DOT)]
        tiles.append((render_feat(shapes, 160, SHEET_GRAY), f"№{27 + i} · {title}"))
    path = os.path.join(DOCS, "icons_feat_sheet.png")
    feat_sheet(tiles).save(path)
    written.append(path)

    for p in written:
        print("wrote", os.path.relpath(p, ROOT))


if __name__ == "__main__":
    main()
