#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Генератор дизайн-концептов Duo (Шаг 0.1).
Единый знак «Duo»: два переплетённых штриха-полусердца (мы + я) + искра-точка.
Варианты: Light / Dark / Nothing (dot-matrix) / Cozy (домик+сердце), слой <monochrome>.
Также генерирует SVG-превью уютных фоновых узоров и сводный лист concepts.svg.

Запуск: python3 tools/design/generate_design_assets.py
Все пути — относительно корня репозитория.
"""
import math
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DESIGN = os.path.join(ROOT, "docs", "design")
RES_DRAWABLE = os.path.join(ROOT, "app", "src", "main", "res", "drawable")
RES_MIPMAP = os.path.join(ROOT, "app", "src", "main", "res", "mipmap-anydpi-v26")

# ---------------------------------------------------------------- знак «Duo»

def heart_point(t: float):
    x = 16 * math.sin(t) ** 3
    y = 13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t)
    return x, y


def fit_transform(box_w=56.0, box_h=56.0, cx=54.0, cy=55.0):
    """Масштаб/смещение, чтобы кривая сердца вписалась в бокс по центру."""
    pts = [heart_point(t / 360.0 * 2 * math.pi) for t in range(361)]
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    w = max(xs) - min(xs)
    h = max(ys) - min(ys)
    s = min(box_w / w, box_h / h)
    ox = cx - s * (max(xs) + min(xs)) / 2
    oy = cy + s * (max(ys) + min(ys)) / 2  # y вниз → инверсия
    return s, ox, oy


S, OX, OY = fit_transform()


def mark_point(t):
    x, y = heart_point(t)
    return OX + S * x, OY - S * y


def polyline(t0, t1, steps=90):
    return [mark_point(t0 + (t1 - t0) * i / steps) for i in range(steps + 1)]


def poly_path(pts, close=False):
    d = "M {:.2f},{:.2f}".format(*pts[0])
    for p in pts[1:]:
        d += " L {:.2f},{:.2f}".format(*p)
    return d + (" Z" if close else "")


# правая половина: t ∈ [0, π] (x ≥ 0), левая: t ∈ [π, 2π]; зазоры на кончике и у ямки
PI = math.pi
RIGHT_HALF = polyline(0.10 * PI, 0.94 * PI)
LEFT_HALF = polyline(1.06 * PI, 1.90 * PI)
FULL_HEART = polyline(0.0, 2.0 * PI, steps=220)

SPARK = (80.0, 28.0)   # «искра» — фирменная точка
SPARK_R = 3.4


def circle_path(cx, cy, r):
    return ("M {:.2f},{:.2f} a {:.2f},{:.2f} 0 1,0 {:.2f},0 a {:.2f},{:.2f} 0 1,0 {:.2f},0 Z"
            .format(cx - r, cy, r, r, 2 * r, r, r, -2 * r))


# --------------------------------------------------- dot-matrix (Nothing)

def dot_matrix_path(step=5.0, r=1.15, sample=420):
    dots = {}
    for half in (RIGHT_HALF, LEFT_HALF):
        n = len(half)
        for i in range(sample + 1):
            x, y = half[min(n - 1, int(i * (n - 1) / sample))]
            gx = round((x - 2.5) / step) * step + 2.5
            gy = round((y - 2.5) / step) * step + 2.5
            if 20 <= gx <= 88 and 20 <= gy <= 88:
                dots[(gx, gy)] = True
    return "".join(circle_path(gx, gy, r) for (gx, gy) in sorted(dots))


# ---------------------------------------------------------- варианты иконок

LIGHT_BG = ('<path android:pathData="M0,0h108v108h-108z"><aapt:attr name="android:fillColor">'
            '<gradient android:startX="0" android:startY="0" android:endX="0" android:endY="108" android:type="linear">'
            '<item android:offset="0" android:color="#FFF8F0"/>'
            '<item android:offset="1" android:color="#F8E5D3"/></gradient></aapt:attr></path>'
            '<path android:pathData="M22,20m-26,0a26,26 0 1,0 52,0a26,26 0 1,0 -52,0" android:fillColor="#40FFFFFF"/>')

LIGHT_FG = (
    '<path android:pathData="{}" android:strokeColor="#D96A46" android:strokeWidth="7.2" '
    'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>'.format(poly_path(LEFT_HALF)) +
    '<path android:pathData="{}" android:strokeColor="#6E9455" android:strokeWidth="7.2" '
    'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>'.format(poly_path(RIGHT_HALF)) +
    '<path android:pathData="{}" android:fillColor="#D94F52"/>'.format(circle_path(*SPARK, SPARK_R))
)

DARK_BG = ('<path android:pathData="M0,0h108v108h-108z" android:fillColor="#171220"/>'
           '<path android:pathData="M28,22m-30,0a30,30 0 1,0 60,0a30,30 0 1,0 -60,0" android:fillColor="#2E2140"/>'
           '<path android:pathData="M88,92m-34,0a34,34 0 1,0 68,0a34,34 0 1,0 -68,0" android:fillColor="#241A33"/>')

DARK_FG = (
    '<path android:pathData="{}" android:strokeColor="#5A3C66" android:strokeWidth="11" '
    'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>'.format(poly_path(LEFT_HALF)) +
    '<path android:pathData="{}" android:strokeColor="#4A4080" android:strokeWidth="11" '
    'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>'.format(poly_path(RIGHT_HALF)) +
    '<path android:pathData="{}" android:strokeColor="#FF9373" android:strokeWidth="7.2" '
    'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>'.format(poly_path(LEFT_HALF)) +
    '<path android:pathData="{}" android:strokeColor="#A08CFF" android:strokeWidth="7.2" '
    'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>'.format(poly_path(RIGHT_HALF)) +
    '<path android:pathData="{}" android:fillColor="#FF5A5F"/>'.format(circle_path(*SPARK, SPARK_R))
)

NOTHING_BG = '<path android:pathData="M0,0h108v108h-108z" android:fillColor="#FF000000"/>'

NOTHING_FG = (
    '<path android:pathData="{}" android:fillColor="#FFFFFFFF"/>'.format(dot_matrix_path()) +
    '<path android:pathData="{}" android:fillColor="#FFFF0000"/>'.format(circle_path(*SPARK, 3.6))
)

COZY_BG = ('<path android:pathData="M0,0h108v108h-108z" android:fillColor="#F7E9DC"/>'
           '<path android:pathData="M84,24m-30,0a30,30 0 1,0 60,0a30,30 0 1,0 -60,0" android:fillColor="#E9D7F2"/>')

COZY_HOUSE = ("M 32,82 L 32,55 A 22,22 0 0 1 76,55 L 76,82")
COZY_GROUND = "M 24,82 L 84,82"
COZY_HEART_FULL = poly_path(polyline(0.0, 2 * PI, steps=200), close=True)


def cozy_heart_path():
    """Маленькое сердечко в двери дома (сдвиг + масштаб от полного сердца)."""
    pts = [(54 + (x - 54) * 0.34, 68 + (y - 55) * 0.34) for (x, y) in FULL_HEART]
    return poly_path(pts, close=True)


COZY_FG = (
    '<path android:pathData="{}" android:strokeColor="#B4552D" android:strokeWidth="6.5" '
    'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>'.format(COZY_HOUSE) +
    '<path android:pathData="{}" android:strokeColor="#B4552D" android:strokeWidth="6.5" '
    'android:strokeLineCap="round" android:fillColor="#00000000"/>'.format(COZY_GROUND) +
    '<path android:pathData="{}" android:fillColor="#D9553F"/>'.format(cozy_heart_path())
)

MONO_FG = (
    '<path android:pathData="{}" android:strokeColor="#FFFFFFFF" android:strokeWidth="7.6" '
    'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>'.format(poly_path(LEFT_HALF)) +
    '<path android:pathData="{}" android:strokeColor="#FFFFFFFF" android:strokeWidth="7.6" '
    'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"/>'.format(poly_path(RIGHT_HALF)) +
    '<path android:pathData="{}" android:fillColor="#FFFFFFFF"/>'.format(circle_path(*SPARK, SPARK_R))
)

# ------------------------------------------------------------------- SVG

def svg_icon(bg_body, fg_body, title):
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="432" height="432">\n'
        '<title>{}</title>\n'
        '<defs><linearGradient id="lg" x1="0" y1="0" x2="0" y2="1">'
        '<stop offset="0" stop-color="#FFF8F0"/><stop offset="1" stop-color="#F8E5D3"/>'
        '</linearGradient></defs>\n'
        '{}\n{}\n</svg>\n'
    ).format(title, bg_body, fg_body)


def vd_to_svg_paths(vd_paths):
    """Грубая конверсия сгенерированных VD-фрагментов в SVG (формы у нас одинаковые)."""
    out = vd_paths
    out = out.replace("android:pathData=", "d=")
    out = out.replace("android:fillColor=", "fill=")
    out = out.replace("android:strokeColor=", "stroke=")
    out = out.replace("android:strokeWidth=", "stroke-width=")
    out = out.replace("android:strokeLineCap=", "stroke-linecap=")
    out = out.replace("android:strokeLineJoin=", "stroke-linejoin=")
    return out


SVG_LIGHT_BG = '<rect width="108" height="108" fill="url(#lg)"/><circle cx="22" cy="20" r="26" fill="#ffffff" opacity="0.25"/>'
SVG_DARK_BG = ('<rect width="108" height="108" fill="#171220"/>'
               '<circle cx="28" cy="22" r="30" fill="#2E2140"/>'
               '<circle cx="88" cy="92" r="34" fill="#241A33"/>')
SVG_NOTHING_BG = '<rect width="108" height="108" fill="#000000"/>'
SVG_COZY_BG = '<rect width="108" height="108" fill="#F7E9DC"/><circle cx="84" cy="24" r="30" fill="#E9D7F2"/>'

# ------------------------------------------------- уютные фоновые узоры

def pattern_dashboard(c, w=1.6, op=1.0):
    return f'''<g stroke="{c}" stroke-width="{w}" fill="none" opacity="{op}" stroke-linecap="round" stroke-linejoin="round">
  <path d="M 60,150 L 60,98 A 44,44 0 0 1 148,98 L 148,150"/>
  <path d="M 46,150 L 162,150"/>
  <rect x="86" y="102" width="36" height="30" rx="4"/>
  <path d="M 104,102 L 104,132 M 86,117 L 122,117"/>
  <path d="M 74,120 q 6,26 0,30"/>
  <path d="M 0,196 q 60,-26 120,0 t 120,0 t 120,0"/>
  <path d="M 0,214 q 60,-22 120,0 t 120,0 t 120,0"/>
  <circle cx="300" cy="56" r="16"/>
  <path d="M 300,32 L 300,24 M 324,56 L 332,56 M 300,80 L 300,88 M 276,56 L 268,56"/>
</g>'''


def pattern_recipes(c, w=1.6, op=1.0):
    return f'''<g stroke="{c}" stroke-width="{w}" fill="none" opacity="{op}" stroke-linecap="round" stroke-linejoin="round">
  <path d="M 70,210 C 74,160 66,120 78,64"/>
  <path d="M 74,140 C 52,132 44,116 42,102 C 60,104 72,116 74,132"/>
  <path d="M 72,110 C 92,100 100,86 100,72 C 84,76 74,88 72,102"/>
  <path d="M 78,84 C 60,78 54,64 54,52 C 70,54 78,66 78,78"/>
  <path d="M 190,206 C 196,150 186,116 198,60"/>
  <path d="M 194,150 C 172,144 164,128 162,114 C 180,116 192,128 194,144"/>
  <path d="M 192,120 C 212,110 220,96 220,82 C 204,86 194,98 192,112"/>
  <ellipse cx="300" cy="86" rx="22" ry="14"/>
  <path d="M 284,96 C 288,150 286,180 290,212"/>
  <circle cx="252" cy="60" r="5"/><circle cx="268" cy="44" r="3.5"/><circle cx="346" cy="52" r="4"/>
  <circle cx="120" cy="46" r="4"/><circle cx="150" cy="38" r="3"/>
</g>'''


def pattern_tasks(c, w=1.6, op=1.0):
    leaves = ""
    for x, y, rot in ((70, 80, -30), (150, 130, 20), (230, 84, -20), (310, 136, 30), (110, 180, -15)):
        leaves += f'<path d="M {x},{y} C {x + 18},{y - 16} {x + 34},{y - 12} {x + 40},{y - 2} C {x + 26},{y + 12} {x + 10},{y + 10} {x},{y} Z" transform="rotate({rot} {x} {y})"/>'
    return f'''<g stroke="{c}" stroke-width="{w}" fill="none" opacity="{op}" stroke-linecap="round" stroke-linejoin="round">
  <path d="M 0,70 q 45,-30 90,0 t 90,0 t 90,0 t 90,0"/>
  <path d="M 0,128 q 45,-30 90,0 t 90,0 t 90,0 t 90,0"/>
  <path d="M 0,186 q 45,-30 90,0 t 90,0 t 90,0 t 90,0"/>
  {leaves}
</g>'''


def pattern_finance(c, w=1.6, op=1.0):
    return f'''<g stroke="{c}" stroke-width="{w}" fill="none" opacity="{op}" stroke-linecap="round" stroke-linejoin="round">
  <path d="M 20,60 C 90,20 270,20 340,60"/>
  <path d="M 20,100 C 90,60 270,60 340,100"/>
  <path d="M 20,140 C 90,100 270,100 340,140"/>
  <path d="M 20,180 C 90,140 270,140 340,180"/>
  <circle cx="180" cy="118" r="26"/>
  <path d="M 180,102 L 180,134 M 170,110 C 170,104 190,104 190,111 C 190,120 170,118 170,127 C 170,134 190,134 190,128"/>
  <circle cx="70" cy="196" r="3"/><circle cx="300" cy="196" r="3"/><circle cx="180" cy="212" r="3"/>
</g>'''


def svg_pattern(body, bg, title):
    return (f'<?xml version="1.0" encoding="UTF-8"?>\n'
            f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 360 240" width="720" height="480">\n'
            f'<title>{title}</title>\n<rect width="360" height="240" fill="{bg}"/>\n{body}\n</svg>\n')


# ------------------------------------------------------ сводный лист

def concept_sheet():
    def tile(x, y, bg, fg, label):
        return f'''<g transform="translate({x},{y})">
  <rect x="-8" y="-8" width="216" height="216" rx="36" fill="#101014" opacity="0.06"/>
  <clipPath id="clip{x}{y}"><rect width="200" height="200" rx="34"/></clipPath>
  <g clip-path="url(#clip{x}{y})" transform="scale(1.852)">{bg}{fg}</g>
  <text x="100" y="248" text-anchor="middle" font-family="sans-serif" font-size="22" fill="#26222B">{label}</text>
</g>'''

    def strip(x, y, body, label, bg):
        return f'''<g transform="translate({x},{y})">
  <rect width="560" height="150" rx="18" fill="{bg}" stroke="#00000012"/>
  <g transform="scale(1.556,0.58)">{body}</g>
  <text x="16" y="136" font-family="sans-serif" font-size="18" fill="#26222B">{label}</text>
</g>'''

    sheet = f'''<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1240 1120" width="1240" height="1120">
<rect width="1240" height="1120" fill="#FDFBF8"/>
<text x="48" y="64" font-family="sans-serif" font-size="38" font-weight="700" fill="#26222B">Duo — концепты иконок и фонов (Шаг 0.1)</text>
<text x="48" y="100" font-family="sans-serif" font-size="20" fill="#6B6472">Единый знак: два переплетённых штриха-полусердца + искра-точка. Вариант Cozy — домик с сердцем.</text>
{tile(60, 150, SVG_LIGHT_BG, vd_to_svg_paths(LIGHT_FG), "DuoIconLight — Светлая")}
{tile(360, 150, SVG_DARK_BG, vd_to_svg_paths(DARK_FG), "DuoIconDark — Тёмная")}
{tile(660, 150, SVG_NOTHING_BG, vd_to_svg_paths(NOTHING_FG), "DuoIconNothing — Nothing OS")}
{tile(960, 150, SVG_COZY_BG, vd_to_svg_paths(COZY_FG), "DuoIconCozy — Символичная")}
<text x="48" y="500" font-family="sans-serif" font-size="26" font-weight="600" fill="#26222B">Слой monochrome (системные тематические иконки Android 13+)</text>
<g transform="translate(48,520)">
  <rect width="140" height="140" rx="24" fill="#26222B"/>
  <g transform="scale(1.296)">{vd_to_svg_paths(MONO_FG)}</g>
  <g transform="translate(170,0)">
    <rect width="140" height="140" rx="24" fill="#E9E4DC"/>
    <g transform="scale(1.296)" opacity="0.55">{vd_to_svg_paths(MONO_FG)}</g>
  </g>
</g>
<text x="48" y="740" font-family="sans-serif" font-size="26" font-weight="600" fill="#26222B">Уютные фоновые узоры (прозрачность 5–10% под контентом экрана)</text>
{strip(48, 760, pattern_dashboard("#B4552D", 1.6, 0.9), "Дашборд — домик, окошко и мягкие линии", "#FBEFE4")}
{strip(630, 760, pattern_recipes("#6E9455", 1.6, 0.9), "Рецепты и продукты — травы и кухонная утварь", "#F2F5EC")}
{strip(48, 930, pattern_tasks("#7A6BB4", 1.6, 0.9), "Задачи — геометрические волны и листья", "#F0EDF8")}
{strip(630, 930, pattern_finance("#4E7F92", 1.6, 0.9), "Финансы и ЖКХ — минималистичные мягкие линии", "#EAF1F4")}
</svg>
'''
    return sheet


# ------------------------------------------------------------------- вывод

def write(path, content):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write(content)
    print("written:", os.path.relpath(path, ROOT))


def vector(body):
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    xmlns:aapt="http://schemas.android.com/aapt"\n'
            '    android:width="108dp" android:height="108dp"\n'
            '    android:viewportWidth="108" android:viewportHeight="108">\n'
            + body + '\n</vector>\n')


def adaptive(icon):
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            f'    <background android:drawable="@drawable/ic_duo_{icon}_bg"/>\n'
            f'    <foreground android:drawable="@drawable/ic_duo_{icon}_fg"/>\n'
            '    <monochrome android:drawable="@drawable/ic_duo_monochrome"/>\n'
            '</adaptive-icon>\n')


def main():
    svg_bgs = {"light": SVG_LIGHT_BG, "dark": SVG_DARK_BG, "nothing": SVG_NOTHING_BG, "cozy": SVG_COZY_BG}
    for name, bg, fg, title in (
        ("light", LIGHT_BG, LIGHT_FG, "DuoIconLight"),
        ("dark", DARK_BG, DARK_FG, "DuoIconDark"),
        ("nothing", NOTHING_BG, NOTHING_FG, "DuoIconNothing"),
        ("cozy", COZY_BG, COZY_FG, "DuoIconCozy"),
    ):
        write(os.path.join(RES_DRAWABLE, f"ic_duo_{name}_bg.xml"), vector(bg))
        write(os.path.join(RES_DRAWABLE, f"ic_duo_{name}_fg.xml"), vector(fg))
        write(os.path.join(DESIGN, "icons", f"duo_icon_{name}.svg"),
              svg_icon(svg_bgs[name], vd_to_svg_paths(fg), title))
    write(os.path.join(RES_DRAWABLE, "ic_duo_monochrome.xml"), vector(MONO_FG))
    write(os.path.join(DESIGN, "icons", "duo_monochrome.svg"),
          svg_icon('<rect width="108" height="108" fill="#26222B"/>', vd_to_svg_paths(MONO_FG), "Duo monochrome"))

    for name in ("light", "dark", "nothing", "cozy"):
        write(os.path.join(RES_MIPMAP, f"ic_launcher_{name}.xml"), adaptive(name))

    write(os.path.join(DESIGN, "backgrounds", "bg_dashboard.svg"),
          svg_pattern(pattern_dashboard("#B4552D"), "#FBEFE4", "Дашборд"))
    write(os.path.join(DESIGN, "backgrounds", "bg_recipes.svg"),
          svg_pattern(pattern_recipes("#6E9455"), "#F2F5EC", "Рецепты и продукты"))
    write(os.path.join(DESIGN, "backgrounds", "bg_tasks.svg"),
          svg_pattern(pattern_tasks("#7A6BB4"), "#F0EDF8", "Задачи"))
    write(os.path.join(DESIGN, "backgrounds", "bg_finance.svg"),
          svg_pattern(pattern_finance("#4E7F92"), "#EAF1F4", "Финансы и ЖКХ"))

    write(os.path.join(DESIGN, "concepts.svg"), concept_sheet())
    print("done")


if __name__ == "__main__":
    main()
