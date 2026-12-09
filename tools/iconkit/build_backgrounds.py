#!/usr/bin/env python3
"""Уютные полупрозрачные фоновые иллюстрации Duo.

Каждый паттерн — авторская иллюстрация в портретной области 360×800, рисуется
векторно и живёт в приложении как VectorDrawable. Прозрачность задаётся не в
файле, а в приложении (ползунок 0–20%), поэтому вектор полностью одноцветный
и красится любым цветом темы.
"""
from __future__ import annotations

import math
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RES = os.path.join(ROOT, "app/src/main/res/drawable")
ASSETS = os.path.join(ROOT, "docs/assets/backgrounds")
W, H = 360, 800


def f(v):
    s = f"{v:.2f}".rstrip("0").rstrip(".")
    return s if s not in ("-0", "") else "0"


def circle(cx, cy, r):
    return (f"M{f(cx - r)},{f(cy)} a{f(r)},{f(r)} 0 0 1 {f(2 * r)},0 "
            f"a{f(r)},{f(r)} 0 0 1 {f(-2 * r)},0 Z")


def stroke_path(d, width, color="#FFFFFF", alpha=1.0, cap="round"):
    return (f'<path android:pathData="{d}" android:strokeColor="{color}" '
            f'android:strokeWidth="{width}" android:strokeAlpha="{alpha}" '
            f'android:strokeLineCap="{cap}" android:strokeLineJoin="round" android:fillColor="#00000000"/>')


def fill_path(d, color="#FFFFFF", alpha=1.0):
    return f'<path android:pathData="{d}" android:fillColor="{color}" android:fillAlpha="{alpha}"/>'


# ------------------------------------------------------------------ Дом / Дашборд
def bg_home():
    els = []
    # тёплый дом внизу справа — контур + свет окна
    els.append(stroke_path(
        "M196,690 L196,560 Q196,552 204,552 L308,552 Q316,552 316,560 L316,690", 2.2, alpha=.85))
    # крыша
    els.append(stroke_path("M182,566 L252,496 L322,566", 2.2, alpha=.85))
    # труба
    els.append(stroke_path("M286,524 L286,500 Q286,494 292,494 L300,494", 2.2, alpha=.7))
    # окно с крестовиной
    els.append(stroke_path("M238,596 L238,636 L262,636 L262,596 Z", 1.8, alpha=.6))
    els.append(stroke_path("M238,616 L262,616 M250,596 L250,636", 1.4, alpha=.5))
    # мягкое свечение вокруг окна — контурные дуги
    els.append(stroke_path("M226,586 Q250,566 274,586", 1.5, alpha=.30))
    els.append(stroke_path("M220,574 Q250,548 280,574", 1.3, alpha=.20))
    els.append(stroke_path("M216,620 L216,606 M284,620 L284,606 M216,612 L284,612", 1.3, alpha=.18))
    # дым из трубы — завитки
    els.append(stroke_path("M296,486 C288,470 304,458 296,442 C290,430 300,420 294,408", 1.6, alpha=.45))
    # дом поменьше слева сверху
    els.append(stroke_path("M40,268 L40,196 L132,196 M132,268 L132,196", 1.8, alpha=.35))
    els.append(stroke_path("M28,202 L86,152 L144,202", 1.8, alpha=.35))
    els.append(stroke_path("M70,226 L70,258 L100,258 L100,226 Z", 1.4, alpha=.28))
    # переплетающиеся линии (символ пары) + два маленьких сердца
    els.append(stroke_path("M18,392 C90,336 150,448 226,388 C292,336 330,404 352,378", 1.6, alpha=.42))
    els.append(stroke_path("M18,424 C92,470 148,362 226,422 C294,474 332,404 352,432", 1.6, alpha=.40))
    els.append(fill_path(
        "M96,318 C88,312 92,302 100,306 C108,302 112,312 96,322 Z", alpha=.42))
    els.append(fill_path(
        "M286,336 C280,332 283,324 288,327 C293,324 296,332 286,340 Z", alpha=.36))
    return els


# -------------------------------------------------------------- Травы / Кухня
def bg_kitchen():
    els = []

    def sprig(x, y, h, lean, leaves=5, alpha=.42):
        # стебель
        els.append(stroke_path(
            f"M{f(x)},{f(y)} C{f(x + lean * .35)},{f(y - h * .45)} {f(x + lean * .8)},{f(y - h * .8)} "
            f"{f(x + lean)},{f(y - h)}", 1.7, alpha=alpha))
        for i in range(leaves):
            t = (i + .7) / (leaves + .4)
            lx = x + lean * t * t
            ly = y - h * t
            side = 1 if i % 2 == 0 else -1
            size = 9 - abs(t - .55) * 9
            ex = lx + side * (11 + size)
            ey = ly - 12 - size
            els.append(stroke_path(
                f"M{f(lx)},{f(ly)} Q{f(lx + side * size)},{f(ly - size * 1.4)} {f(ex)},{f(ey)}", 1.5,
                alpha=alpha * .95))

    sprig(44, 236, 132, 10, leaves=5, alpha=.40)
    sprig(78, 220, 96, -8, leaves=3, alpha=.30)
    sprig(268, 258, 118, -12, leaves=4, alpha=.38)
    # лавровый лист и звездочка специи
    els.append(stroke_path("M120,206 C134,192 152,196 154,212 C146,226 128,224 120,206 Z", 1.5, alpha=.38))
    els.append(fill_path(circle(148, 208, 1.8), alpha=.32))
    # баночка со специей (низ слева)
    els.append(stroke_path("M46,604 L46,676 Q46,684 54,684 L98,684 Q106,684 106,676 L106,604 Z", 1.7, alpha=.4))
    els.append(stroke_path("M40,592 L112,592 L112,606 L40,606 Z", 1.7, alpha=.36))
    els.append(fill_path(circle(70, 628, 4), alpha=.30))
    els.append(fill_path(circle(84, 650, 3), alpha=.26))
    els.append(fill_path(circle(62, 656, 2.5), alpha=.24))
    # венчик стоит справа, над доской
    els.append(stroke_path("M318,536 L318,588", 1.6, alpha=.34))
    els.append(stroke_path("M306,588 C306,614 330,614 330,588 Z", 1.5, alpha=.32))
    els.append(stroke_path("M310,596 L326,596 M312,605 L324,605", 1.2, alpha=.26))
    # летящие травяные травинки
    for (x, y, s) in [(180, 320, 1), (208, 352, -1), (176, 392, 1), (240, 300, -1)]:
        els.append(stroke_path(f"M{x},{y} q{6 * s},-10 {14 * s},-12", 1.3, alpha=.30))

    # ---- нижняя «кухонная полка»: кастрюля с паром, доска, пучок трав ----
    # кастрюля (по центру, над нижней карточкой)
    els.append(stroke_path("M150,614 L244,614 L240,672 Q239,680 231,680 L163,680 Q155,680 154,672 Z", 1.7, alpha=.36))
    els.append(stroke_path("M144,604 L250,604", 1.8, alpha=.34))
    els.append(fill_path(circle(197, 598, 3.2), alpha=.30))
    # пар: три мягкие дуги над крышкой
    for dx, a in ((-26, .20), (0, .24), (26, .20)):
        els.append(stroke_path(
            f"M{188 + dx},588 C{180 + dx},572 {196 + dx},564 {188 + dx},548", 1.4, alpha=a))
    # разделочная доска (правее, чуть ниже)
    els.append(stroke_path(
        "M258,640 L330,640 Q342,640 342,652 L342,662 Q342,674 330,674 L258,674 Q250,674 250,662 L250,652 Q250,640 258,640 Z",
        1.6, alpha=.32))
    els.append(fill_path(circle(352, 657, 4.2), alpha=.26))
    # пучок трав слева снизу — заполняет пустоту
    sprig(28, 660, 118, 16, leaves=4, alpha=.26)
    sprig(78, 700, 86, -10, leaves=3, alpha=.22)
    return els


# --------------------------------------------------------------- Волны / Задачи
def bg_tasks():
    els = []

    def wave(y0, amp, alpha, width=1.8, phase=0.0):
        pts = []
        for i in range(0, 25):
            x = 14 + i * (332 / 24)
            y = y0 + amp * math.sin(phase + i / 24 * math.pi * 2)
            pts.append((x, y))
        d = f"M{f(pts[0][0])},{f(pts[0][1])} " + " ".join(
            f"L{f(p[0])},{f(p[1])}" for p in pts[1:])
        els.append(stroke_path(d, width, alpha=alpha))

    # заливные волны-ленты (низкий alpha, цвет темы)
    def band(y0, thick, alpha):
        top, bottom = [], []
        for i in range(0, 25):
            x = 0 + i * (360 / 24)
            y = y0 + 16 * math.sin(i / 24 * math.pi * 2)
            top.append((x, y))
            bottom.append((x, y + thick))
        d = ("M" + f"{top[0][0]},{top[0][1]} "
             + " ".join(f"L{p[0]},{p[1]}" for p in top[1:])
             + " " + " ".join(f"L{p[0]},{p[1]}" for p in reversed(bottom)) + " Z")
        els.append(fill_path(d, alpha=alpha))

    band(286, 26, .10)
    band(352, 34, .08)
    band(430, 22, .06)
    wave(272, 10, .34)
    wave(330, 14, .30, phase=1.1)
    wave(400, 10, .24, phase=2.2)
    # листья-«перья» по волнам
    for (x, y, rot, s) in [(78, 284, -20, 1.0), (196, 322, 15, .9), (296, 288, -12, .8)]:
        a = math.radians(rot)
        dx, dy = math.cos(a), math.sin(a)
        els.append(stroke_path(
            f"M{f(x)},{f(y)} Q{f(x + 18 * dx)},{f(y + 14 * s * dy - 14)} {f(x + 30 * dx)},{f(y + 26 * dy)}", 1.5,
            alpha=.36))
        els.append(stroke_path(
            f"M{f(x + 8 * dx)},{f(y + 6 * dy)} L{f(x + 26 * dx)},{f(y + 6 * dy)}", 1.2, alpha=.28))
    # геометрические кольца (ритм, спокойствие)
    els.append(stroke_path(circle(286, 560, 46), 1.6, alpha=.30))
    els.append(stroke_path(circle(286, 560, 70), 1.4, alpha=.22))
    els.append(stroke_path(circle(74, 640, 34), 1.5, alpha=.26))
    els.append(fill_path(circle(286, 560, 4), alpha=.34))
    els.append(fill_path(circle(74, 640, 3), alpha=.30))
    # галочка — символ выполненной задачи, очень деликатно
    els.append(stroke_path("M236,668 L252,684 L282,650", 2.2, alpha=.32))
    # пунктирные строки-чеклист
    for i, y in enumerate([712, 744, 776]):
        for j in range(0, 8 - i):
            x = 40 + j * 34
            els.append(stroke_path(f"M{x},{y} L{x + 18},{y}", 2.4, alpha=.22))
    return els


# ------------------------------------------------------------- Линии / Финансы
def bg_money():
    els = []
    # плавная восходящая кривая
    els.append(stroke_path("M18,690 C84,650 116,694 168,636 C214,584 248,614 300,548 C320,522 336,506 348,486",
                           2.0, alpha=.40))
    els.append(stroke_path("M18,738 C92,706 128,744 186,690 C238,642 274,668 348,606", 1.7, alpha=.30))
    # точки на кривой
    for (x, y, r) in [(84, 662, 3.2), (168, 636, 3.6), (248, 604, 3.0), (300, 548, 3.4)]:
        els.append(fill_path(circle(x, y, r), alpha=.36))
        els.append(stroke_path(circle(x, y, r + 6), 1.3, alpha=.24))
    # колонки-диаграмма
    bars = [(40, 520, 26, 46), (78, 496, 26, 70), (116, 470, 26, 96)]
    for (x, y, w, h) in bars:
        els.append(stroke_path(f"M{x},{y + h} L{x},{y + 8} Q{x},{y} {x + 8},{y} L{x + w - 8},{y} "
                               f"Q{x + w},{y} {x + w},{y + 8} L{x + w},{y + h}", 1.7, alpha=.34))
    # монета сближения бюджетов
    els.append(stroke_path(circle(292, 316, 30), 1.8, alpha=.34))
    els.append(stroke_path(circle(292, 316, 20), 1.3, alpha=.24))
    els.append(fill_path(circle(292, 316, 3.4), alpha=.32))
    # квитанции ЖКХ — лист с волнистым низом
    els.append(stroke_path("M54,344 L54,452 Q54,458 60,458 L120,458 Q126,458 126,452 L126,344 Z", 1.6, alpha=.30))
    els.append(stroke_path("M68,368 L112,368 M68,388 L112,388 M68,408 L100,408 M68,428 L92,428", 1.4, alpha=.24))
    els.append(fill_path(circle(238, 470, 2.6), alpha=.28))
    els.append(fill_path(circle(324, 690, 2.6), alpha=.26))
    # крупные спокойные кольца внизу — «копилка пары»
    els.append(stroke_path(circle(64, 700, 38), 1.7, alpha=.28))
    els.append(stroke_path(circle(64, 700, 56), 1.4, alpha=.20))
    els.append(stroke_path(circle(268, 640, 26), 1.5, alpha=.24))
    # ступенчатые монетки
    for i, (x, y) in enumerate([(150, 744), (186, 744), (222, 744), (168, 716), (204, 716), (186, 688)]):
        els.append(stroke_path(circle(x, y, 12), 1.4, alpha=.26))
    return els


PATTERNS = {
    "bg_pattern_home": (bg_home, "Дашборд: уютный дом, переплетение и сердца"),
    "bg_pattern_kitchen": (bg_kitchen, "Рецепты и продукты: травы, специи, утварь"),
    "bg_pattern_tasks": (bg_tasks, "Задачи: волны, листья, кольца"),
    "bg_pattern_money": (bg_money, "Финансы и ЖКХ: мягкие линии, графики, монета"),
}


def write_android(name, els, comment):
    body = "\n".join("    " + e for e in
                     [el.replace(" __no__", "") for el in els])
    xml = (f'<?xml version="1.0" encoding="utf-8"?>\n'
           f'<!-- Сгенерировано tools/iconkit/build_backgrounds.py. {comment}. -->\n'
           f'<!-- Одноцветный вектор: цвет подставляется темой, прозрачность — ползунком в настройках. -->\n'
           f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
           f'    android:width="360dp" android:height="800dp"\n'
           f'    android:viewportWidth="360" android:viewportHeight="800">\n'
           f'{body}\n</vector>\n')
    with open(os.path.join(RES, f"{name}.xml"), "w") as fh:
        fh.write(xml)


def write_svg(name, els, comment):
    body = "\n  ".join(
        e.replace("android:pathData", "d").replace("android:strokeColor", "stroke")
         .replace("android:strokeWidth", "stroke-width").replace("android:strokeAlpha", "stroke-opacity")
         .replace("android:strokeLineCap", "stroke-linecap").replace("android:strokeLineJoin", "stroke-linejoin")
         .replace("android:fillColor", "fill").replace("android:fillAlpha", "fill-opacity")
         .replace("android:", "")
        for e in els).replace(" __no__", "")
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" width="360" height="800" viewBox="0 0 360 800">\n'
           f'  <title>{comment}</title>\n'
           f'  <g color="#8C6B4F">\n  {body}\n  </g>\n</svg>\n')
    with open(os.path.join(ASSETS, f"{name}.svg"), "w") as fh:
        fh.write(svg)


def main():
    os.makedirs(RES, exist_ok=True)
    os.makedirs(ASSETS, exist_ok=True)
    for name, (fn, comment) in PATTERNS.items():
        els = fn()
        write_android(name, els, comment)
        write_svg(name, els, comment)
        print("pattern", name, len(els), "элементов")


if __name__ == "__main__":
    main()
