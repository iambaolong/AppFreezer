#!/usr/bin/env python3
"""生成「快冻」应用图标：PNG 自适应图标 + 旧版图标 + 预览图。"""
import math
import os

from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
DIST = os.path.join(ROOT, "dist")
SS = 4  # 超采样倍数

C1 = (70, 82, 30)    # 橄榄绿亮
C2 = (44, 52, 22)    # 橄榄绿深
FG = (244, 242, 230)  # 米白雪花
FG_SOLID = FG + (255,)


def background(size):
    """斜向渐变 + 左上角柔光。"""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 255))
    d = ImageDraw.Draw(img)
    for i in range(2 * size - 1):
        t = i / float(2 * (size - 1))
        color = (
            int(C1[0] + (C2[0] - C1[0]) * t),
            int(C1[1] + (C2[1] - C1[1]) * t),
            int(C1[2] + (C2[2] - C1[2]) * t),
            255,
        )
        d.line([(i, 0), (0, i)], fill=color)

    glow = Image.new("L", (size, size), 0)
    gd = ImageDraw.Draw(glow)
    cx, cy = size * 0.22, size * 0.12
    r = size * 0.75
    gd.ellipse([cx - r, cy - r, cx + r, cy + r], fill=80)
    glow = glow.filter(ImageFilter.GaussianBlur(size * 0.22))
    overlay = Image.new("RGBA", (size, size), (FG[0], FG[1], FG[2], 0))
    overlay.putalpha(glow)
    img.alpha_composite(overlay)
    return img


def snowflake(size, radius_units, width_units=3.6, glow=True):
    """在 108 单位网格上绘制六角雪花，返回同尺寸透明图层。"""
    ppu = size / 108.0
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    cx = cy = size / 2.0
    radius = radius_units * ppu
    width = max(2, int(round(width_units * ppu)))
    dots = [(cx, cy)]

    for k in range(6):
        angle = math.radians(90 + k * 60)
        ex = cx + radius * math.cos(angle)
        ey = cy - radius * math.sin(angle)
        d.line([cx, cy, ex, ey], fill=FG_SOLID, width=width)
        dots.append((ex, ey))

        for t, branch in ((0.62, 0.28),):
            bx = cx + radius * t * math.cos(angle)
            by = cy - radius * t * math.sin(angle)
            for sign in (-1, 1):
                ba = angle + sign * math.radians(45)
                tx = bx + radius * branch * math.cos(ba)
                ty = by - radius * branch * math.sin(ba)
                d.line([bx, by, tx, ty], fill=FG_SOLID, width=width)
                dots.append((tx, ty))

    # 圆头端点
    r = width * 0.42
    for px, py in dots:
        d.ellipse([px - r, py - r, px + r, py + r], fill=FG_SOLID)

    # 外圈细环
    ring_r = 33.0 * ppu
    ring_w = max(1, int(round(0.9 * ppu)))
    d.ellipse(
        [cx - ring_r, cy - ring_r, cx + ring_r, cy + ring_r],
        outline=FG + (28,),
        width=ring_w,
    )

    if glow:
        halo = layer.filter(ImageFilter.GaussianBlur(max(1, size * 0.018)))
        alpha = halo.split()[3].point(lambda a: int(a * 0.35))
        halo.putalpha(alpha)
        result = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        result.alpha_composite(halo)
        result.alpha_composite(layer)
        return result
    return layer


def rounded_mask(size, radius_ratio=0.22):
    mask = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(mask)
    radius = size * radius_ratio
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    return mask


def circle_mask(size):
    mask = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(mask)
    d.ellipse([0, 0, size - 1, size - 1], fill=255)
    return mask


def save(img, folder, name):
    path = os.path.join(RES, folder)
    os.makedirs(path, exist_ok=True)
    img.save(os.path.join(path, name + ".png"), optimize=True)


def build_legacy(size, mask):
    canvas = size * SS
    bg = background(canvas)
    fg = snowflake(canvas, radius_units=27.5, width_units=3.9)
    bg.alpha_composite(fg)
    bg.putalpha(mask(canvas))
    return bg.resize((size, size), Image.LANCZOS)


def build_foreground(size):
    canvas = size * SS
    fg = snowflake(canvas, radius_units=26, width_units=3.6)
    return fg.resize((size, size), Image.LANCZOS)


def build_background(size):
    canvas = size * SS
    return background(canvas).resize((size, size), Image.LANCZOS)


def main():
    densities = {
        "mipmap-mdpi": (48, 108),
        "mipmap-hdpi": (72, 162),
        "mipmap-xhdpi": (96, 216),
        "mipmap-xxhdpi": (144, 324),
        "mipmap-xxxhdpi": (192, 432),
    }
    for folder, (legacy_size, adaptive_size) in densities.items():
        save(build_legacy(legacy_size, rounded_mask), folder, "ic_launcher")
        save(build_legacy(legacy_size, circle_mask), folder, "ic_launcher_round")
        save(build_foreground(adaptive_size), folder, "ic_launcher_foreground")
        save(build_background(adaptive_size), folder, "ic_launcher_background")

    os.makedirs(DIST, exist_ok=True)
    preview = build_legacy(512, lambda s: rounded_mask(s, 0.22))
    preview.save(os.path.join(DIST, "icon-preview.png"))
    print("icons generated")


if __name__ == "__main__":
    main()
