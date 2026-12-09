#!/usr/bin/env python3
"""Генератор иконок и фонов Duo.

Один источник правды (эта геометрия) → SVG-концепты + Android VectorDrawable
(foreground / background / monochrome) + PNG-превью. Рисуем в пространстве
адаптивной иконки 108×108 (безопасная зона — окружность d=66 вокруг центра).

Запуск:  python3 tools/iconkit/build_icons.py
"""
from __future__ import annotations

import math
import os
import re

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
ASSETS_SVG = os.path.join(ROOT, "docs/assets/icons")
ASSETS_PNG = os.path.join(ROOT, "docs/assets/icons")
RES_DRAWABLE = os.path.join(ROOT, "app/src/main/res/drawable")

# ---------------------------------------------------------------- утилиты пути
def fmt(v: float) -> str:
    s = f"{v:.2f}".rstrip("0").rstrip(".")
    return s if s not in ("-0", "") else "0"


def circle_path(cx: float, cy: float, r: float) -> str:
    """Круг как pathData (VectorDrawable не знает <circle>)."""
    return (f"M{fmt(cx - r)},{fmt(cy)} "
            f"a{fmt(r)},{fmt(r)} 0 0 1 {fmt(2 * r)},0 "
            f"a{fmt(r)},{fmt(r)} 0 0 1 {fmt(-2 * r)},0 Z")


def rect_path(x, y, w, h, rx) -> str:
    if rx <= 0:
        return f"M{fmt(x)},{fmt(y)} h{fmt(w)} v{fmt(h)} h{fmt(-w)} Z"
    return (f"M{fmt(x + rx)},{fmt(y)} h{fmt(w - 2 * rx)} "
            f"a{fmt(rx)},{fmt(rx)} 0,0 1,{fmt(rx)},{fmt(rx)} "
            f"v{fmt(h - 2 * rx)} "
            f"a{fmt(rx)},{fmt(rx)} 0,0 1,{fmt(-rx)},{fmt(rx)} "
            f"h{fmt(-(w - 2 * rx))} "
            f"a{fmt(rx)},{fmt(rx)} 0,0 1,{fmt(-rx)},{fmt(-rx)} "
            f"v{fmt(-(h - 2 * rx))} "
            f"a{fmt(rx)},{fmt(rx)} 0,0 1,{fmt(rx)},{fmt(-rx)} Z")


def ring_path(cx, cy, r) -> str:
    """Окружность для stroke-рендера (замкнутая)."""
    return (f"M{fmt(cx - r)},{fmt(cy)} "
            f"a{fmt(r)},{fmt(r)} 0 1 1 {fmt(2 * r)},0 "
            f"a{fmt(r)},{fmt(r)} 0 1 1 {fmt(-2 * r)},0 Z")


def heart_path(cx, cy, s) -> str:
    """Сердце: ширина ≈ 2s, высота ≈ 1.72s, острие внизу в (cx, cy+0.72s)."""
    return (f"M{fmt(cx)},{fmt(cy + s * 0.72)} "
            f"C{fmt(cx - s * 1.30)},{fmt(cy - s * 0.05)} {fmt(cx - s * 0.72)},{fmt(cy - s * 1.08)} {fmt(cx)},{fmt(cy - s * 0.36)} "
            f"C{fmt(cx + s * 0.72)},{fmt(cy - s * 1.08)} {fmt(cx + s * 1.30)},{fmt(cy - s * 0.05)} {fmt(cx)},{fmt(cy + s * 0.72)} Z")


def rounded_polygon(points, r=4.0) -> str:
    """Замкнутый полигон со скруглёнными вершинами (квадратичные сплайны)."""
    n = len(points)
    out = []
    for i in range(n):
        prev = points[(i - 1) % n]
        cur = points[i]
        nxt = points[(i + 1) % n]
        v1 = (prev[0] - cur[0], prev[1] - cur[1])
        v2 = (nxt[0] - cur[0], nxt[1] - cur[1])
        l1 = math.hypot(*v1) or 1
        l2 = math.hypot(*v2) or 1
        t = min(r, 0.42 * l1, 0.42 * l2)
        p_in = (cur[0] + v1[0] / l1 * t, cur[1] + v1[1] / l1 * t)
        p_out = (cur[0] + v2[0] / l2 * t, cur[1] + v2[1] / l2 * t)
        if i == 0:
            out.append(f"M{fmt(p_in[0])},{fmt(p_in[1])}")
        else:
            out.append(f"L{fmt(p_in[0])},{fmt(p_in[1])}")
        out.append(f"Q{fmt(cur[0])},{fmt(cur[1])} {fmt(p_out[0])},{fmt(p_out[1])}")
    out.append("Z")
    return " ".join(out)


def roof_path(x0, y0, x1, y1, apex_x, apex_y, r=4.0) -> str:
    """Двускатная крыша со скруглёнными углами."""
    return rounded_polygon([(x0, y1), (apex_x, apex_y), (x1, y1)], r)


def teardrop_path(cx, cy, r) -> str:
    ty = cy - r * 1.75
    return (f"M{fmt(cx)},{fmt(ty)} "
            f"C{fmt(cx + r * 1.12)},{fmt(cy - r * 0.35)} {fmt(cx + r * 1.05)},{fmt(cy + r * 0.92)} {fmt(cx)},{fmt(cy + r)} "
            f"C{fmt(cx - r * 1.05)},{fmt(cy + r * 0.92)} {fmt(cx - r * 1.12)},{fmt(cy - r * 0.35)} {fmt(cx)},{fmt(ty)} Z")


# ---------------------------------------------------------------- модель фигур
class Fill:
    def __init__(self, color=None, gradient=None, opacity=1.0):
        self.color = color
        self.gradient = gradient  # dict(kind, x1,y1,x2,y2, stops=[(offset,color)])
        self.opacity = opacity


class Shape:
    """d — pathData, fill — Fill, stroke — (color, width) или None."""

    def __init__(self, d, fill: Fill | None, stroke=None, even_odd=False):
        self.d = d
        self.fill = fill
        self.stroke = stroke
        self.even_odd = even_odd


def shape_rect(x, y, w, h, rx, fill, stroke=None):
    return Shape(rect_path(x, y, w, h, rx), fill, stroke)


def shape_circle(cx, cy, r, fill, stroke=None):
    return Shape(circle_path(cx, cy, r), fill, stroke)


def svg_shape(shape: Shape) -> str:
    f = shape.fill
    attrs = []
    if f is None or (f.color is None and f.gradient is None):
        attrs.append('fill="none"')
    elif f.gradient:
        attrs.append(f'fill="url(#{f.gradient["id"]})"')
    else:
        attrs.append(f'fill="{f.color}"')
    if f is not None and f.opacity != 1.0:
        attrs.append(f'opacity="{f.opacity}"')
    if shape.stroke:
        color, width = shape.stroke
        attrs.append(f'stroke="{color}" stroke-width="{width}"')
    if getattr(shape, "even_odd", False):
        attrs.append('fill-rule="evenodd"')
    return f'<path d="{shape.d}" {" ".join(attrs)}/>'


def svg_doc(shapes, defs_svg="", size=108, plain_bg=None):
    bg = f'<rect width="108" height="108" fill="{plain_bg}"/>' if plain_bg else ""
    body = "\n  ".join(svg_shape(s) for s in shapes)
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" '
            f'viewBox="0 0 108 108">\n  <defs>\n{defs_svg}\n  </defs>\n  {bg}\n  {body}\n</svg>')


def gradient_defs(g):
    stops = "".join(f'<stop offset="{o}" stop-color="{c}"/>' for o, c in g["stops"])
    _unused_stops = "".join(
        f'<item android:offset="{o}" android:color="{c}"/>' for o, c in g["stops"])
    if g["kind"] == "linear":
        return (f'<linearGradient id="{g["id"]}" gradientUnits="userSpaceOnUse" '
                f'x1="{g["x1"]}" y1="{g["y1"]}" x2="{g["x2"]}" y2="{g["y2"]}">{stops}</linearGradient>')
    return (f'<radialGradient id="{g["id"]}" gradientUnits="userSpaceOnUse" '
            f'cx="{g["cx"]}" cy="{g["cy"]}" r="{g["r"]}">{stops}</radialGradient>')


# ---------------------------------------------------------------- геометрия иконок
def house_shapes(body_color, roof_grad, window_glow, window_heart, extras=(), body_ring=None):
    """Домик с сердцем-окошком. Всё внутри safe-zone (r=33 от центра 54,54)."""
    shapes = []
    # тёплое свечение из окна
    if window_glow:
        shapes.append(shape_circle(54, 67.5, 15.5, Fill("#FFC46B", opacity=window_glow)))
    # крыша
    shapes.append(Shape(roof_path(27.5, 57.5, 80.5, 57.5, 54, 29.5, r=4.2), Fill(gradient=roof_grad)))
    # корпус
    shapes.append(shape_rect(33, 55, 42, 29, 9, Fill(body_color),
                             stroke=body_ring))
    # сердце-окошко
    shapes.append(Shape(heart_path(54, 67.5, 9.4), Fill(window_heart)))
    shapes.extend(extras)
    return shapes


GRAD_ROOF_LIGHT = dict(id="roofLight", kind="linear", x1=27, y1=29, x2=81, y2=58,
                       stops=[(0, "#EA7B52"), (1, "#C4503A")])
GRAD_ROOF_DARK = dict(id="roofDark", kind="linear", x1=27, y1=29, x2=81, y2=58,
                      stops=[(0, "#F6B092"), (1, "#E0714C")])
GRAD_BG_LIGHT = dict(id="bgLight", kind="linear", x1=0, y1=0, x2=108, y2=108,
                     stops=[(0, "#FFF8EE"), (1, "#F5DDC1")])
GRAD_BG_DARK = dict(id="bgDark", kind="linear", x1=0, y1=0, x2=108, y2=108,
                    stops=[(0, "#251D2D"), (1, "#120E17")])
GRAD_BG_COZY = dict(id="bgCozy", kind="linear", x1=0, y1=0, x2=108, y2=108,
                    stops=[(0, "#F4ECFC"), (1, "#DBCBF2")])


def icon_light():
    extras = [
        # мягкое «небо» — тёплые блики
        shape_circle(25, 25, 1.7, Fill("#E9A88C", opacity=0.85)),
        shape_circle(84, 33, 2.0, Fill("#E9A88C", opacity=0.6)),
        shape_circle(87, 73, 1.5, Fill("#E9A88C", opacity=0.5)),
    ]
    shapes = house_shapes("#FFFDF8", GRAD_ROOF_LIGHT, window_glow=0.5,
                          window_heart="#FFB65A", extras=extras)
    return shapes, gradient_defs(GRAD_BG_LIGHT)


def icon_dark():
    orb = gradient_defs(dict(id="orbDark", kind="radial", cx=54, cy=58, r=46,
                             stops=[(0, "#4A3562"), (1, "#211A2B")]))
    extras = [
        shape_circle(24, 25, 1.6, Fill("#FFC46B", opacity=0.95)),
        shape_circle(85, 33, 1.9, Fill("#E2734F", opacity=0.9)),
        shape_circle(88, 72, 1.3, Fill("#FFC46B", opacity=0.7)),
        shape_circle(20, 67, 1.3, Fill("#E2734F", opacity=0.6)),
        shape_circle(66, 92, 1.2, Fill("#FFC46B", opacity=0.5)),
        # маленькое сердечко-соседка над крышей
        Shape(heart_path(72, 26, 3.4), Fill("#FFC46B", opacity=0.85)),
    ]
    shapes = [shape_circle(54, 58, 44, Fill(gradient=dict(id="orbDark", kind="radial",
                                                         cx=54, cy=58, r=46,
                                                         stops=[(0, "#4A3562"), (1, "#211A2B")])))]
    shapes += house_shapes("#332A3E", GRAD_ROOF_DARK, window_glow=0.26,
                           window_heart="#FFCB79", extras=extras,
                           body_ring=("#53425F", 1.1))
    return shapes, gradient_defs(GRAD_BG_DARK)


def dot_matrix_house(dot_r=1.55, step=4.6):
    """Точечный домик: точки сэмплируем по контуру (крыша, стены, сердце-окно)."""
    dots = []

    def add(x, y, r=dot_r, color="#FFFFFF"):
        dots.append((x, y, r, color))

    def line(x1, y1, x2, y2):
        dist = math.hypot(x2 - x1, y2 - y1)
        n = max(1, round(dist / step))
        for i in range(n + 1):
            t = i / n
            add(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t)

    # крыша — два ската с закруглением у вершины
    line(27.5, 57.0, 51.0, 31.0)
    line(57.0, 31.0, 80.5, 57.0)
    # карниз — точечные «ступеньки» по краям
    line(27.0, 58.2, 81.0, 58.2)
    # стены
    line(33.0, 61.0, 33.0, 83.5)
    line(75.0, 61.0, 75.0, 83.5)
    # окно-сердце: контур мини-сердца из точек (верхние доли + острие)
    cx, cy = 54.0, 68.6
    lobes = [(49.6, 66.4, 1.25), (52.2, 65.2, 1.25), (55.8, 65.2, 1.25), (58.4, 66.4, 1.25),
             (48.4, 68.8, 1.2), (59.6, 68.8, 1.2), (50.2, 71.0, 1.2), (57.8, 71.0, 1.2),
             (54.0, 73.2, 1.25)]
    for (hx, hy, hr) in lobes:
        add(hx, hy, hr)
    return dots


def icon_nothing():
    shapes = []
    for (x, y, r, color) in dot_matrix_house():
        shapes.append(shape_circle(x, y, r, Fill(color)))
    # фирменная красная точка — «пульс» дома ровно в сердечке-окне
    shapes.append(shape_circle(54, 68.6, 2.3, Fill("#FF0000")))
    return shapes, ""


def icon_cozy():
    """Две переплетённые капли + сердечко-пересечение — символ пары."""
    shapes = [
        Shape(teardrop_path(42.6, 63.5, 15.0), Fill("#F2A0BE")),
        Shape(teardrop_path(65.4, 63.5, 15.0), Fill("#8C73D6", opacity=0.95)),
        Shape(heart_path(54, 66.0, 5.6), Fill("#FFF7FC")),
        shape_circle(54, 25.5, 2.3, Fill("#F2A0BE", opacity=0.9)),
        # искры
        shape_circle(34, 30, 1.4, Fill("#B39BE8", opacity=0.8)),
        shape_circle(76, 33, 1.6, Fill("#F2A0BE", opacity=0.7)),
        shape_circle(88, 62, 1.2, Fill("#B39BE8", opacity=0.6)),
        shape_circle(20, 58, 1.2, Fill("#F2A0BE", opacity=0.6)),
    ]
    return shapes, gradient_defs(GRAD_BG_COZY)


ICONS = {
    "light": dict(fn=icon_light, bg="#FFF8EE", bg_grad=GRAD_BG_LIGHT, name="DuoIconLight"),
    "dark": dict(fn=icon_dark, bg="#120E17", bg_grad=GRAD_BG_DARK, name="DuoIconDark"),
    "nothing": dict(fn=icon_nothing, bg="#000000", bg_grad=None, name="DuoIconNothing"),
    "cozy": dict(fn=icon_cozy, bg="#F4ECFC", bg_grad=GRAD_BG_COZY, name="DuoIconCozy"),
}

# ---------------------------------------------------------------- запись
def write_svg(path, shapes, defs, bg_color, bg_grad):
    d = defs
    if bg_grad:
        d = (d + "\n" + gradient_defs(bg_grad)) if d else gradient_defs(bg_grad)
        bg = f'<path d="{rect_path(0, 0, 108, 108, 0)}" fill="url(#{bg_grad["id"]})"/>'
    else:
        bg = f'<path d="{rect_path(0, 0, 108, 108, 0)}" fill="{bg_color}"/>'
    body = "\n  ".join(svg_shape(s) for s in shapes)
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" viewBox="0 0 108 108">\n'
           f'  <defs>\n{d}\n  </defs>\n  {bg}\n  {body}\n</svg>\n')
    with open(path, "w") as f:
        f.write(svg)


def vd_path(shape: Shape, indent="    ") -> str:
    """Одна фигура → VectorDrawable <path> (градиент через aapt:attr)."""
    attrs = [f'android:pathData="{shape.d}"']
    f = shape.fill
    grad_xml = ""
    if f and f.gradient:
        g = f.gradient
        stops = "".join(
            f'\n{indent}      <item android:offset="{o}" android:color="{c}"/>' for o, c in g["stops"])
        if g["kind"] == "linear":
            grad_xml = (f'\n{indent}  <aapt:attr name="android:fillColor">\n'
                        f'{indent}    <gradient android:type="linear" '
                        f'android:startX="{g["x1"]}" android:startY="{g["y1"]}" '
                        f'android:endX="{g["x2"]}" android:endY="{g["y2"]}">{stops}\n'
                        f'{indent}    </gradient>\n{indent}  </aapt:attr>')
        else:
            grad_xml = (f'\n{indent}  <aapt:attr name="android:fillColor">\n'
                        f'{indent}    <gradient android:type="radial" '
                        f'android:centerX="{g["cx"]}" android:centerY="{g["cy"]}" android:gradientRadius="{g["r"]}">{stops}\n'
                        f'{indent}    </gradient>\n{indent}  </aapt:attr>')
    elif f and f.color:
        attrs.append(f'android:fillColor="{f.color}"')
    elif f and f.gradient:
        # aapt:attr идёт вложенным элементом, без android:fillColor в атрибутах
        pass
    else:
        attrs.append('android:fillColor="#00000000"')
    if f and f.opacity != 1.0:
        attrs.append(f'android:fillAlpha="{f.opacity}"')
    if shape.stroke:
        color, width = shape.stroke
        attrs.append(f'android:strokeColor="{color}" android:strokeWidth="{width}"')
    if getattr(shape, "even_odd", False):
        attrs.append('android:fillType="evenOdd"')
    return f'{indent}<path {" ".join(attrs)}>{grad_xml}{indent}</path>' if grad_xml else \
        f'{indent}<path {" ".join(attrs)}/>'


def write_vd(path, shapes, comment, bg_grad=None, bg_color=None):
    body = "\n".join(vd_path(s) for s in shapes)
    head = ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<!-- Сгенерировано tools/iconkit/build_icons.py, правки вносить там. -->\n'
            f'<!-- {comment} -->\n')
    if bg_grad or bg_color:
        bgshape = Shape(rect_path(0, 0, 108, 108, 0),
                        Fill(gradient=bg_grad) if bg_grad else Fill(bg_color))
        body = vd_path(bgshape) + "\n" + body
    xml = (f'{head}<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
           f'    xmlns:aapt="http://schemas.android.com/aapt"\n'
           f'    android:width="108dp" android:height="108dp"\n'
           f'    android:viewportWidth="108" android:viewportHeight="108">\n'
           f'{body}\n</vector>\n')
    with open(path, "w") as f:
        f.write(xml)


def monochrome_shapes(kind):
    """<monochrome>: один цвет, система перекрасит сама. Домик + сердце-вырез."""
    if kind == "nothing":
        return [shape_circle(x, y, r, Fill("#FFFFFF")) for (x, y, r, _c) in dot_matrix_house()]
    body = rect_path(33, 55, 42, 29, 9)
    heart_hole = heart_path(54, 66.5, 8.0)
    shapes = [
        Shape(roof_path(27.5, 57.5, 80.5, 57.5, 54, 29.5, r=4.2), Fill("#FFFFFF")),
        Shape(body + " " + heart_hole, Fill("#FFFFFF"), even_odd=True),
    ]
    return shapes


def monochrome_heart_cutout():
    """Монограмма: домик + сердце, читаемая в один цвет (без вырезов)."""
    return [
        # крыша
        Shape(roof_path(22.5, 57.5, 85.5, 57.5, 54, 25.5, r=4.5), Fill("#FFFFFF")),
        # корпус с «окном» чуть ниже
        shape_rect(29, 55, 50, 32, 10, Fill("#FFFFFF")),
    ]


def build():
    os.makedirs(ASSETS_SVG, exist_ok=True)
    os.makedirs(ASSETS_PNG, exist_ok=True)
    os.makedirs(RES_DRAWABLE, exist_ok=True)
    for kind, meta in ICONS.items():
        shapes, defs = meta["fn"]()
        name = meta["name"]
        write_svg(os.path.join(ASSETS_SVG, f"{kind}.svg"), shapes, defs, meta["bg"], meta["bg_grad"])
        # foreground = только знак (без фона)
        write_vd(os.path.join(RES_DRAWABLE, f"ic_launcher_foreground_{kind}.xml"), shapes,
                 f"{name}: foreground (108dp, safe-zone 66dp)")
        # monochrome
        mono = monochrome_shapes(kind)
        write_vd(os.path.join(RES_DRAWABLE, f"ic_launcher_monochrome_{kind}.xml"), mono,
                 f"{name}: monochrome для тематических иконок Android 13+")
        print("icon", kind, "->", name)


if __name__ == "__main__":
    build()
