#!/usr/bin/env python3
"""Превью иконок Duo: рендер VectorDrawable-пайплайна в PNG.

Читает те же XML, что попадут в APK (app/src/main/res/drawable/ic_launcher_*.xml),
рисует pathData (M/L/Q/C/A/Z, все команды, включая относительные) с градиентами
через numpy-сэмплинг. Так превью 1:1 повторяет то, что увидит система.

Запуск:  python3 tools/iconkit/preview.py <outdir> [--mask circle|squircle|rounded]
"""
from __future__ import annotations

import math
import os
import re
import sys
import xml.etree.ElementTree as ET

import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DRAWABLE = os.path.join(ROOT, "app/src/main/res/drawable")
ANDROID = "{http://schemas.android.com/apk/res/android}"
AAPT = "{http://schemas.android.com/aapt}"

TOKEN = re.compile(r"[MmLlHhVvCcSsQqTtAaZz]|-?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?")


def parse_path(d: str):
    """→ список подпутей: [(points Nx2, closed)] с уже развёрнутыми кривыми."""
    tokens = TOKEN.findall(d.replace(",", " "))
    subs, cur_sub = [], []
    cur = np.array([0.0, 0.0])
    start = np.array([0.0, 0.0])
    i, cmd = 0, None
    prev_cmd = None
    last_ctrl = None
    n = len(tokens)

    def nums(k):
        nonlocal i
        if i + k > n:
            raise ValueError("path: не хватает чисел для команды " + str(cmd))
        vals = [float(tokens[i + j]) for j in range(k)]
        i += k
        return vals

    def flush(closed):
        nonlocal cur_sub
        if len(cur_sub) >= 3:
            pts = np.array(cur_sub)
            if closed:
                pts = np.vstack([pts, pts[0]])
            subs.append(pts)
        cur_sub = []

    while i < n:
        t = tokens[i]
        if re.fullmatch(r"[A-Za-z]", t):
            cmd = t
            i += 1
            if cmd in "Zz":
                cur = start.copy()
                flush(True)
                prev_cmd = "Z"
                continue
        rel = cmd.islower()
        c = cmd.upper()
        base = cur if rel else np.zeros(2)
        if c == "M":
            x, y = nums(2)
            cur = np.array([x, y]) if not rel else cur + np.array([x, y])
            flush(False)
            cur_sub = [tuple(cur)]
            start = cur.copy()
            cmd = "l" if rel else "L"
            last_ctrl = None
        elif c == "L":
            x, y = nums(2)
            cur = np.array([x, y]) if not rel else cur + np.array([x, y])
            cur_sub.append(tuple(cur))
            last_ctrl = None
        elif c == "H":
            (x,) = nums(1)
            cur = np.array([x if not rel else cur[0] + x, cur[1]])
            cur_sub.append(tuple(cur))
            last_ctrl = None
        elif c == "V":
            (y,) = nums(1)
            cur = np.array([cur[0], y if not rel else cur[1] + y])
            cur_sub.append(tuple(cur))
            last_ctrl = None
        elif c == "C":
            v = nums(6)
            p1 = np.array(v[0:2]) + base
            p2 = np.array(v[2:4]) + base
            p3 = np.array(v[4:6]) + base
            p0 = cur.copy()
            for s in range(1, 17):
                tt = s / 16
                m = 1 - tt
                pt = m ** 3 * p0 + 3 * m * m * tt * p1 + 3 * m * tt * tt * p2 + tt ** 3 * p3
                cur_sub.append(tuple(pt))
            cur = p3
            last_ctrl = p2
        elif c == "S":
            v = nums(4)
            p1 = 2 * cur - last_ctrl if (prev_cmd in ("C", "S") and last_ctrl is not None) else cur.copy()
            p2 = np.array(v[0:2]) + base
            p3 = np.array(v[2:4]) + base
            p0 = cur.copy()
            for s in range(1, 17):
                tt = s / 16
                m = 1 - tt
                pt = m ** 3 * p0 + 3 * m * m * tt * p1 + 3 * m * tt * tt * p2 + tt ** 3 * p3
                cur_sub.append(tuple(pt))
            cur = p3
            last_ctrl = p2
        elif c == "Q":
            v = nums(4)
            p1 = np.array(v[0:2]) + base
            p2 = np.array(v[2:4]) + base
            p0 = cur.copy()
            for s in range(1, 25):
                tt = s / 24
                m = 1 - tt
                pt = m * m * p0 + 2 * m * tt * p1 + tt * tt * p2
                cur_sub.append(tuple(pt))
            cur = p2
            last_ctrl = p1
        elif c == "T":
            v = nums(2)
            p1 = 2 * cur - last_ctrl if (prev_cmd in ("Q", "T") and last_ctrl is not None) else cur.copy()
            p2 = np.array(v[0:2]) + base
            p0 = cur.copy()
            for s in range(1, 25):
                tt = s / 24
                m = 1 - tt
                pt = m * m * p0 + 2 * m * tt * p1 + tt * tt * p2
                cur_sub.append(tuple(pt))
            cur = p2
            last_ctrl = p1
        elif c == "A":
            v = nums(7)
            rx, ry, rot, large, sweep, x, y = v
            p2 = np.array([x, y]) if not rel else cur + np.array([x, y])
            p0 = cur.copy()
            if rx == 0 or ry == 0:
                cur_sub.append(tuple(p2))
            else:
                for pt in arc_points(p0, rx, ry, rot, int(large), int(sweep), p2):
                    cur_sub.append(tuple(pt))
            cur = p2
            last_ctrl = None
        else:
            raise ValueError("неизвестная команда " + c)
        prev_cmd = c
    flush(False)
    return subs


def arc_points(p0, rx, ry, rot_deg, large, sweep, p1, steps=28):
    """SVG-спека F.6.5: перевод дуги эллипса в центр-параметризацию."""
    phi = math.radians(rot_deg)
    cosp, sinp = math.cos(phi), math.sin(phi)
    dx2 = (p0[0] - p1[0]) / 2.0
    dy2 = (p0[1] - p1[1]) / 2.0
    x1 = cosp * dx2 + sinp * dy2
    y1 = -sinp * dx2 + cosp * dy2
    rx, ry = abs(rx), abs(ry)
    lam = (x1 * x1) / (rx * rx) + (y1 * y1) / (ry * ry)
    if lam > 1:
        rx *= math.sqrt(lam)
        ry *= math.sqrt(lam)
    num = rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1
    den = rx * rx * y1 * y1 + ry * ry * x1 * x1
    coef = math.sqrt(max(0.0, num / den)) if den else 0.0
    if large == sweep:
        coef = -coef
    cx1 = coef * rx * y1 / ry
    cy1 = -coef * ry * x1 / rx
    cx = cosp * cx1 - sinp * cy1 + (p0[0] + p1[0]) / 2
    cy = sinp * cx1 + cosp * cy1 + (p0[1] + p1[1]) / 2
    theta1 = math.atan2((y1 - cy1) / ry, (x1 - cx1) / rx)
    theta2 = math.atan2((-y1 - cy1) / ry, (-x1 - cx1) / rx)
    dtheta = theta2 - theta1
    if sweep and dtheta < 0:
        dtheta += 2 * math.pi
    if not sweep and dtheta > 0:
        dtheta -= 2 * math.pi
    out = []
    for s in range(1, steps + 1):
        th = theta1 + dtheta * s / steps
        xx = cx + rx * math.cos(th) * cosp - ry * math.sin(th) * sinp
        yy = cy + rx * math.cos(th) * sinp + ry * math.sin(th) * cosp
        out.append((xx, yy))
    return out


class Layer:
    def __init__(self, mask: np.ndarray, color: np.ndarray):
        self.mask = mask
        self.color = color  # H×W×3 uint8


class Renderer:
    def __init__(self, size=432, ss=2):
        self.size = size
        self.ss = ss
        self.px = size * ss
        self.scale = self.px / 108.0

    def rasterize(self, d: str, even_odd: bool = False):
        """Растеризация пути.

        even_odd=True (android:fillType="evenOdd") — подпути складываются по XOR,
        поэтому «сердце в окошке» действительно превращается в дырку.
        Иначе всё объединяется (union), как в стандартном nonZero.
        """
        if not even_odd:
            img = Image.new("L", (self.px, self.px), 0)
            dr = ImageDraw.Draw(img)
            for pts in parse_path(d):
                poly = [(p[0] * self.scale, p[1] * self.scale) for p in pts]
                dr.polygon(poly, fill=1)
            return np.array(img, dtype=np.float32)

        acc = np.zeros((self.px, self.px), dtype=np.uint8)
        for pts in parse_path(d):
            sub = Image.new("L", (self.px, self.px), 0)
            dr = ImageDraw.Draw(sub)
            poly = [(p[0] * self.scale, p[1] * self.scale) for p in pts]
            dr.polygon(poly, fill=1)
            acc ^= np.array(sub, dtype=np.uint8)
        return acc.astype(np.float32)

    def gradient_color(self, t: np.ndarray, stops):
        out = np.zeros(t.shape + (3,))
        for k in range(len(stops) - 1):
            o0, c0 = stops[k]
            o1, c1 = stops[k + 1]
            if o1 == o0:
                continue
            m = (t >= o0) & (t <= o1)
            f = (t[m] - o0) / (o1 - o0)
            out[m] = np.array(c0)[None, :] * (1 - f)[:, None] + np.array(c1)[None, :] * f[:, None]
        if stops[-1][0] < 1.0:
            out[t >= stops[-1][0]] = stops[-1][1]
        return out

    def render_file(self, path, bg_fallback=(0, 0, 0)):
        root = ET.parse(path).getroot()
        W = H = self.px
        yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
        canvas = np.zeros((H, W, 4), np.float32)  # RGBA 0..1
        for p in root.findall("path"):
            even_odd = (p.get(ANDROID + "fillType") == "evenOdd")
            mask = self.rasterize(p.get(ANDROID + "pathData"), even_odd=even_odd)
            alpha = mask * float(p.get(ANDROID + "fillAlpha", 1))
            color = None
            grad = p.find(f"{AAPT}attr[@name='android:fillColor']/gradient")
            if grad is not None:
                stops = []
                for it in grad.findall("item"):
                    off = float(it.get(ANDROID + "offset"))
                    hexc = it.get(ANDROID + "color")
                    c = tuple(int(hexc[i:i + 2], 16) for i in (1, 3, 5))
                    stops.append((off, c))
                stops.sort()
                if grad.get(ANDROID + "type") == "linear":
                    x0 = float(grad.get(ANDROID + "startX")) * self.scale
                    y0 = float(grad.get(ANDROID + "startY")) * self.scale
                    x1 = float(grad.get(ANDROID + "endX")) * self.scale
                    y1 = float(grad.get(ANDROID + "endY")) * self.scale
                    vx, vy = x1 - x0, y1 - y0
                    denom = vx * vx + vy * vy or 1
                    t = np.clip(((xx - x0) * vx + (yy - y0) * vy) / denom, 0, 1)
                else:
                    cx = float(grad.get(ANDROID + "centerX")) * self.scale
                    cy = float(grad.get(ANDROID + "centerY")) * self.scale
                    r = float(grad.get(ANDROID + "gradientRadius")) * self.scale
                    t = np.clip(np.hypot(xx - cx, yy - cy) / r, 0, 1)
                color = self.gradient_color(t, stops)
            else:
                hexc = p.get(ANDROID + "fillColor", "#00000000")
                if len(hexc) == 9:      # #AARRGGBB
                    rgbc = [int(hexc[i:i + 2], 16) for i in (3, 5, 7)]
                    alpha = alpha * (int(hexc[1:3], 16) / 255.0)
                else:                   # #RRGGBB
                    rgbc = [int(hexc[i:i + 2], 16) for i in (1, 3, 5)]
                color = np.broadcast_to(np.array(rgbc, np.float32), (H, W, 3))
            color = np.asarray(color, np.float32) / 255.0   # 0..255 → 0..1
            a = np.clip(alpha, 0, 1)[..., None]
            canvas[..., :3] = canvas[..., :3] * (1 - a) + color * a
            canvas[..., 3:4] = canvas[..., 3:4] * (1 - a) + a
        out = (np.clip(canvas, 0, 1) * 255).astype(np.uint8)
        return out

    def to_image(self, arr, bg):
        rgb = arr[..., :3].astype(np.float32) / 255.0
        a = arr[..., 3:4].astype(np.float32) / 255.0
        base = np.array(bg, np.float32) / 255.0
        comp = rgb * a + base * (1 - a)
        img = Image.fromarray((comp * 255).astype(np.uint8))
        return img.resize((self.size, self.size), Image.LANCZOS)


def squircle_mask(size, radius_ratio=0.42):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size - 1, size - 1], radius=int(size * radius_ratio), fill=255)
    return m


def circle_mask(size):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).ellipse([0, 0, size - 1, size - 1], fill=255)
    return m


def main():
    outdir = sys.argv[1] if len(sys.argv) > 1 else "/tmp/preview"
    mask_kind = sys.argv[2] if len(sys.argv) > 2 else "squircle"
    os.makedirs(outdir, exist_ok=True)
    bg_by_kind = {
        "light": (255, 248, 238),
        "dark": (18, 14, 23),
        "nothing": (0, 0, 0),
        "cozy": (244, 236, 252),
    }
    tiles = []
    for kind in ["light", "dark", "nothing", "cozy"]:
        r = Renderer(size=432, ss=2)
        fg = r.render_file(os.path.join(DRAWABLE, f"ic_launcher_foreground_{kind}.xml"))
        img = r.to_image(fg, bg_by_kind[kind])
        # лаунчер-маска (adaptive icon = 72/108 из 108 → центральные 66.7% видимой области)
        crop = int(432 * (72 / 108))
        off = (432 - crop) // 2
        img = img.crop((off, off, off + crop, off + crop)).resize((432, 432), Image.LANCZOS)
        mask = squircle_mask(432) if mask_kind == "squircle" else (
            circle_mask(432) if mask_kind == "circle" else None)
        if mask:
            plate = Image.new("RGB", (432, 432), (236, 233, 228))
            plate.paste(img, (0, 0), mask)
            img = plate
        img.save(os.path.join(outdir, f"icon_{kind}.png"))
        tiles.append(img)
        # monochrome-версия (тематические иконки): вектор на тонированном фоне
        rm = Renderer(size=432, ss=2)
        mono = rm.render_file(os.path.join(DRAWABLE, f"ic_launcher_monochrome_{kind}.xml"))
        mono_img = rm.to_image(mono, (60, 64, 120))
        mono_img.save(os.path.join(outdir, f"icon_{kind}_mono.png"))

    sheet = Image.new("RGB", (432 * 4 + 60 * 5, 432 + 120), (247, 245, 242))
    for i, t in enumerate(tiles):
        sheet.paste(t, (60 + i * (432 + 60), 60))
    sheet.save(os.path.join(outdir, "icons_sheet.png"))
    print("previews ->", outdir)


if __name__ == "__main__":
    main()
